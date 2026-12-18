package com.campuseats.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.campuseats.order.messaging.OrderStatusRedisPublisher;
import com.jayway.jsonpath.JsonPath;

/**
 * order-service with a real Redis: every real status change is published once on "order-status",
 * a no-op status update publishes nothing.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, RedisTestcontainer.class, KafkaTestcontainer.class})
class OrderStatusRedisTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    RedisConnectionFactory connectionFactory;

    @Autowired
    StringRedisTemplate redisTemplate;

    /** Every JSON message received on the channel, like an api-gateway replica would receive it. */
    final List<String> received = new CopyOnWriteArrayList<>();
    RedisMessageListenerContainer subscriber;

    @BeforeEach
    void subscribe() {
        subscriber = new RedisMessageListenerContainer();
        subscriber.setConnectionFactory(connectionFactory);
        subscriber.addMessageListener((message, pattern) -> received.add(new String(message.getBody(), StandardCharsets.UTF_8)),
                new ChannelTopic(OrderStatusRedisPublisher.CHANNEL));
        subscriber.afterPropertiesSet();
        subscriber.start();
        // wait until the subscription is active: publish probes until one comes back
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(100)).until(() -> {
            redisTemplate.convertAndSend(OrderStatusRedisPublisher.CHANNEL, "probe");
            return received.contains("probe");
        });
        received.clear();
    }

    @AfterEach
    void unsubscribe() throws Exception {
        subscriber.destroy();
    }

    @Test
    void everyRealStatusChangeIsPublishedOnceAndNoOpsPublishNothing() throws Exception {
        long orderId = createOrderAs(42L);

        setStatus(orderId, "PREPARING");
        setStatus(orderId, "READY");
        // what a redelivered kitchen job does: no change, so no message
        setStatus(orderId, "PREPARING");
        setStatus(orderId, "READY");

        await().atMost(Duration.ofSeconds(5)).until(() -> messagesFor(orderId).size() >= 2);
        Thread.sleep(500); // give a wrong extra message the chance to arrive
        List<String> messages = messagesFor(orderId);

        assertThat(messages).hasSize(2);
        assertThat((String) JsonPath.read(messages.get(0), "$.status")).isEqualTo("PREPARING");
        assertThat((String) JsonPath.read(messages.get(1), "$.status")).isEqualTo("READY");
        // docs/PLAN.md section 5.3: { orderId, userId, status, changedAt }
        assertThat(((Number) JsonPath.read(messages.get(1), "$.userId")).longValue()).isEqualTo(42L);
        assertThat((String) JsonPath.read(messages.get(1), "$.changedAt")).matches("\\d{4}-\\d{2}-\\d{2}T.*Z");
    }

    @Test
    void placingAnOrderPublishesNoStatusMessage() throws Exception {
        long orderId = createOrderAs(43L);
        Thread.sleep(500);
        assertThat(messagesFor(orderId)).isEmpty();
    }

    // ---------- helpers ----------

    private List<String> messagesFor(long orderId) {
        return received.stream()
                .filter(json -> !"probe".equals(json))
                .filter(json -> ((Number) JsonPath.read(json, "$.orderId")).longValue() == orderId)
                .toList();
    }

    private long createOrderAs(long userId) throws Exception {
        String body = mockMvc.perform(post("/orders")
                        .header("X-User-Id", String.valueOf(userId)).header("X-Username", "user" + userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"menuItemId\":1,\"quantity\":1}]}"))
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
