package com.campuseats.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.campuseats.analytics.config.KafkaConfig;
import com.campuseats.analytics.dto.OrderStatus;
import com.campuseats.analytics.repository.ItemStatRepository;
import com.campuseats.analytics.repository.OrderStatusRepository;
import com.campuseats.analytics.repository.ProcessedEventRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * analytics-service with a real Kafka and PostgreSQL. Events are sent to "order-events" exactly as
 * order-service sends them (String key = orderId, JSON value), and read by the real @KafkaListener.
 * Every test uses its own random order id and item name, so the tests do not see each other's data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OrderEventProcessingTest {

    static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    ConsumerFactory<String, String> consumerFactory;
    @Autowired
    MockMvc mockMvc;
    @Autowired
    OrderStatusRepository orderStatusRepository;
    @Autowired
    ItemStatRepository itemStatRepository;
    @Autowired
    ProcessedEventRepository processedEventRepository;

    final long orderId = ThreadLocalRandom.current().nextLong(1_000_000, 1_000_000_000);
    final String item = "Test item " + UUID.randomUUID();

    @Test
    void newOrderAppearsInTheStatistics() throws Exception {
        String before = stats();

        send(created(UUID.randomUUID(), 3));

        await().atMost(TIMEOUT).until(() -> orderStatusRepository.existsById(orderId));
        assertThat(quantitySold()).isEqualTo(3);
        String after = stats();
        assertThat(totalOrders(after)).isEqualTo(totalOrders(before) + 1);
        assertThat(count(after, "PENDING")).isEqualTo(count(before, "PENDING") + 1);
        assertThat(count(after, "PREPARING")).isEqualTo(count(before, "PREPARING"));
        assertThat(count(after, "READY")).isEqualTo(count(before, "READY"));
    }

    @Test
    void duplicateEventChangesNothing() {
        UUID eventId = UUID.randomUUID();
        String event = created(eventId, 3);
        send(event);
        await().atMost(TIMEOUT).until(() -> orderStatusRepository.existsById(orderId));

        send(event);   // the same event delivered again
        // a later event of the same order (same partition) proves the duplicate has been handled
        UUID later = UUID.randomUUID();
        send(statusChanged(later, "PENDING", "PREPARING"));
        await().atMost(TIMEOUT).until(() -> processedEventRepository.existsById(later));

        assertThat(quantitySold()).as("quantity counted once").isEqualTo(3);
        assertThat(orderStatusRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.PREPARING);
    }

    @Test
    void statusNeverMovesBackwards() {
        send(created(UUID.randomUUID(), 1));
        send(statusChanged(UUID.randomUUID(), "PENDING", "READY"));
        UUID backwards = UUID.randomUUID();
        send(statusChanged(backwards, "PENDING", "PREPARING"));   // e.g. a late, out-of-date event

        await().atMost(TIMEOUT).until(() -> processedEventRepository.existsById(backwards));
        assertThat(orderStatusRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.READY);
    }

    @Test
    void invalidEventsGoToTheDeadLetterTopicAndDoNotBlockLaterEvents() {
        String notJson = "this is not JSON " + UUID.randomUUID();
        String unknownType = "{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"order.cancelled\",\"orderId\":"
                + orderId + ",\"status\":\"READY\",\"occurredAt\":\"2026-12-18T12:00:00Z\"}";
        // same key = same partition: the valid event waits behind the two invalid ones
        send(notJson);
        send(unknownType);
        send(created(UUID.randomUUID(), 2));

        await().atMost(TIMEOUT).until(() -> orderStatusRepository.existsById(orderId));
        assertThat(quantitySold()).isEqualTo(2);

        List<ConsumerRecord<String, String>> dead = readDeadLetters(2);
        assertThat(dead).extracting(ConsumerRecord::value).containsExactly(notJson, unknownType);
        assertThat(dead).extracting(ConsumerRecord::key).containsOnly(String.valueOf(orderId));
        String reason = new String(dead.get(1).headers().lastHeader("kafka_dlt-exception-message").value(),
                StandardCharsets.UTF_8);
        assertThat(reason).contains("unknown eventType order.cancelled");
    }

    @Test
    void statsEndpointListsEveryStatus() throws Exception {
        mockMvc.perform(get("/stats"))
                .andExpect(status().isOk())
                .andExpect(r -> assertThat(r.getResponse().getContentAsString())
                        .contains("\"totalOrders\"", "\"PENDING\"", "\"PREPARING\"", "\"READY\"", "\"popularItems\""));
    }

    // ---------- helpers ----------

    private String created(UUID eventId, int quantity) {
        return """
                {"eventId":"%s","eventType":"order.created","orderId":%d,"userId":7,"status":"PENDING",
                 "items":[{"menuItemId":1,"name":"%s","quantity":%d,"unitPrice":18.50}],
                 "total":%d,"occurredAt":"2026-12-18T12:00:00Z"}""".formatted(eventId, orderId, item, quantity,
                quantity * 18);
    }

    private String statusChanged(UUID eventId, String oldStatus, String newStatus) {
        return """
                {"eventId":"%s","eventType":"order.status-changed","orderId":%d,"userId":7,
                 "oldStatus":"%s","status":"%s","occurredAt":"2026-12-18T12:00:05Z"}"""
                .formatted(eventId, orderId, oldStatus, newStatus);
    }

    private void send(String value) {
        kafkaTemplate.send(KafkaConfig.ORDER_EVENTS_TOPIC, String.valueOf(orderId), value).join();
    }

    private long quantitySold() {
        return itemStatRepository.findById(item).orElseThrow().getQuantitySold();
    }

    private String stats() throws Exception {
        return mockMvc.perform(get("/stats")).andReturn().getResponse().getContentAsString();
    }

    private static long totalOrders(String json) {
        return ((Number) JsonPath.read(json, "$.totalOrders")).longValue();
    }

    private static long count(String json, String status) {
        return ((Number) JsonPath.read(json, "$.ordersByStatus." + status)).longValue();
    }

    /** Reads the dead-letter topic from the beginning and returns the records of this test's order. */
    private List<ConsumerRecord<String, String>> readDeadLetters(int expected) {
        Properties overrides = new Properties();
        overrides.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (Consumer<String, String> consumer =
                     consumerFactory.createConsumer("test-" + UUID.randomUUID(), "test", null, overrides)) {
            consumer.subscribe(List.of(KafkaConfig.DEAD_LETTER_TOPIC));
            List<ConsumerRecord<String, String>> found = new java.util.ArrayList<>();
            long deadline = System.currentTimeMillis() + TIMEOUT.toMillis();
            while (found.size() < expected && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                    if (String.valueOf(orderId).equals(record.key())) {
                        found.add(record);
                    }
                }
            }
            return found;
        }
    }
}
