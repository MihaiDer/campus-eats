package com.campuseats.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.mockito.InOrder;
import org.springframework.test.web.servlet.MockMvc;

import com.campuseats.order.config.KafkaConfig;
import com.jayway.jsonpath.JsonPath;

/**
 * order-service with a real Kafka: placing an order publishes order.created, every real status
 * change publishes order.status-changed, a no-op status update publishes nothing.
 * All events of one order have key = orderId and therefore land in the same partition.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, RedisTestcontainer.class, KafkaTestcontainer.class})
class OrderKafkaEventsTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ConsumerFactory<String, String> consumerFactory;

    /** Spies: the real beans, but the test can check which was called first. */
    @MockitoSpyBean
    KafkaTemplate<?, ?> kafkaTemplate;   // Spring Boot declares the bean as KafkaTemplate<?, ?>
    @MockitoSpyBean
    RabbitTemplate rabbitTemplate;

    Consumer<String, String> consumer;

    @BeforeEach
    void subscribe() {
        // a fresh consumer group per test that reads the topic from the beginning
        Properties overrides = new Properties();
        overrides.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        consumer = consumerFactory.createConsumer("test-" + UUID.randomUUID(), "test", null, overrides);
        consumer.subscribe(List.of(KafkaConfig.ORDER_EVENTS_TOPIC));
    }

    @AfterEach
    void close() {
        consumer.close();
    }

    @Test
    void placingAnOrderPublishesOrderCreated() throws Exception {
        long orderId = createOrder();

        List<ConsumerRecord<String, String>> events = eventsOf(orderId, 1);
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().key()).isEqualTo(String.valueOf(orderId));

        String json = events.getFirst().value();
        assertThat((String) JsonPath.read(json, "$.eventType")).isEqualTo("order.created");
        assertThat(UUID.fromString(JsonPath.read(json, "$.eventId"))).isNotNull();
        assertThat(((Number) JsonPath.read(json, "$.orderId")).longValue()).isEqualTo(orderId);
        assertThat((Integer) JsonPath.read(json, "$.userId")).isEqualTo(1);
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("PENDING");
        assertThat((Integer) JsonPath.read(json, "$.items[0].menuItemId")).isEqualTo(1);
        assertThat((String) JsonPath.read(json, "$.items[0].name")).isEqualTo("Pizza Margherita");
        assertThat((Integer) JsonPath.read(json, "$.items[0].quantity")).isEqualTo(2);
        assertThat((Double) JsonPath.read(json, "$.items[0].unitPrice")).isEqualTo(18.5);
        assertThat((Double) JsonPath.read(json, "$.total")).isEqualTo(37.0);
        assertThat((String) JsonPath.read(json, "$.occurredAt")).isNotBlank();
        assertThat(json).doesNotContain("oldStatus");
    }

    @Test
    void onlyRealStatusChangesArePublishedAllInOnePartition() throws Exception {
        long orderId = createOrder();
        setStatus(orderId, "PREPARING");
        setStatus(orderId, "READY");
        // no-ops: what a redelivered kitchen job does
        setStatus(orderId, "PREPARING");
        setStatus(orderId, "READY");

        List<ConsumerRecord<String, String>> events = eventsOf(orderId, 3);
        assertThat(events).extracting(r -> (String) JsonPath.read(r.value(), "$.eventType"))
                .containsExactly("order.created", "order.status-changed", "order.status-changed");
        assertThat(events).extracting(r -> JsonPath.read(r.value(), "$.status").toString())
                .containsExactly("PENDING", "PREPARING", "READY");
        assertThat((String) JsonPath.read(events.get(1).value(), "$.oldStatus")).isEqualTo("PENDING");
        assertThat((String) JsonPath.read(events.get(2).value(), "$.oldStatus")).isEqualTo("PREPARING");
        assertThat(events.get(1).value()).doesNotContain("items");

        assertThat(events).extracting(ConsumerRecord::partition).containsOnly(events.getFirst().partition());
        assertThat(events).extracting(r -> (String) JsonPath.read(r.value(), "$.eventId"))
                .doesNotHaveDuplicates();
    }

    @Test
    void orderCreatedIsQueuedInKafkaBeforeTheKitchenJobIsSent() throws Exception {
        // otherwise the kitchen could report PREPARING before order.created is in the partition
        createOrder();

        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = (KafkaTemplate<String, String>) kafkaTemplate;
        InOrder inOrder = inOrder(kafka, rabbitTemplate);
        inOrder.verify(kafka).send(eq(KafkaConfig.ORDER_EVENTS_TOPIC), anyString(), anyString());
        inOrder.verify(rabbitTemplate).convertAndSend(eq("kitchen"), eq("order.prepare"), any(Object.class));
    }

    @Test
    void theTopicHasThreePartitions() {
        assertThat(consumer.partitionsFor(KafkaConfig.ORDER_EVENTS_TOPIC)).hasSize(3);
    }

    // ---------- helpers ----------

    /** Reads until `expected` events of this order arrived, then 1 s more to catch unexpected extras. */
    private List<ConsumerRecord<String, String>> eventsOf(long orderId, int expected) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        long deadline = System.currentTimeMillis() + 15_000;
        long extraUntil = Long.MAX_VALUE;
        while (System.currentTimeMillis() < Math.min(deadline, extraUntil)) {
            for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                if (record.key().equals(String.valueOf(orderId))) {
                    found.add(record);
                }
            }
            if (found.size() >= expected && extraUntil == Long.MAX_VALUE) {
                extraUntil = System.currentTimeMillis() + 1_000;
            }
        }
        return found;
    }

    private long createOrder() throws Exception {
        String body = mockMvc.perform(post("/orders")
                        .header("X-User-Id", "1").header("X-Username", "alice")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"menuItemId\":1,\"quantity\":2}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private void setStatus(long orderId, String newStatus) throws Exception {
        mockMvc.perform(put("/internal/orders/{id}/status", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + newStatus + "\"}"))
                .andExpect(status().isOk());
    }
}
