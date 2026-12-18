package com.campuseats.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.campuseats.order.config.RabbitConfig;
import com.jayway.jsonpath.JsonPath;

/**
 * order-service with a real PostgreSQL and RabbitMQ:
 * the kitchen job is published after commit, and the order status only moves forward.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, RedisTestcontainer.class, KafkaTestcontainer.class})
class OrderStatusAndKitchenJobTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    RabbitTemplate rabbitTemplate;

    @Autowired
    AmqpAdmin amqpAdmin;

    @BeforeEach
    void emptyTheKitchenQueue() {
        // other test classes also place orders; start every test with an empty queue
        amqpAdmin.purgeQueue(RabbitConfig.QUEUE, false);
    }

    // ---------- kitchen job (RabbitMQ) ----------

    @Test
    void placingAnOrderSendsOneKitchenJob() throws Exception {
        long orderId = createOrder();

        Message message = rabbitTemplate.receive(RabbitConfig.QUEUE, 5000);
        assertThat(message).isNotNull();
        assertThat(message.getMessageProperties().getContentType()).isEqualTo("application/json");

        // the JSON exactly as kitchen-service receives it (docs/PLAN.md section 5.1)
        String json = new String(message.getBody(), StandardCharsets.UTF_8);
        assertThat(((Number) JsonPath.read(json, "$.orderId")).longValue()).isEqualTo(orderId);
        assertThat((String) JsonPath.read(json, "$.items[0].name")).isEqualTo("Pizza Margherita");
        assertThat((Integer) JsonPath.read(json, "$.items[0].quantity")).isEqualTo(2);

        assertThat(rabbitTemplate.receive(RabbitConfig.QUEUE, 500)).as("only one job").isNull();
    }

    @Test
    void rolledBackOrderSendsNoKitchenJob() throws Exception {
        // the second line has an unknown menu item, so the whole transaction rolls back
        mockMvc.perform(post("/orders")
                        .header("X-User-Id", "1").header("X-Username", "alice")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"menuItemId\":1,\"quantity\":1},{\"menuItemId\":9999,\"quantity\":1}]}"))
                .andExpect(status().isBadRequest());

        assertThat(rabbitTemplate.receive(RabbitConfig.QUEUE, 1000)).isNull();
    }

    // ---------- forward-only status ----------

    @Test
    void statusMovesForward() throws Exception {
        long orderId = createOrder();

        setStatus(orderId, "PREPARING").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PREPARING"));
        setStatus(orderId, "READY").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY"));

        mockMvc.perform(get("/orders/{id}", orderId).header("X-User-Id", "1"))
                .andExpect(jsonPath("$.status").value("READY"));
    }

    @Test
    void repeatedOrEarlierStatusDoesNotChangeAReadyOrder() throws Exception {
        long orderId = createOrder();
        setStatus(orderId, "PREPARING");
        setStatus(orderId, "READY");

        // what a redelivered kitchen job does: PREPARING again, then READY again
        setStatus(orderId, "PREPARING").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY"));
        setStatus(orderId, "READY").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY"));
        setStatus(orderId, "PENDING").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY"));
    }

    @Test
    void skippingAStepIsAllowedBecauseItIsStillForward() throws Exception {
        long orderId = createOrder();
        setStatus(orderId, "READY").andExpect(jsonPath("$.status").value("READY"));
    }

    @Test
    void unknownOrderGives404AndInvalidStatusGives400() throws Exception {
        setStatus(999_999L, "READY").andExpect(status().isNotFound());

        long orderId = createOrder();
        setStatus(orderId, "COOKED").andExpect(status().isBadRequest());
        mockMvc.perform(put("/internal/orders/{id}/status", orderId)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- helpers ----------

    private long createOrder() throws Exception {
        String body = mockMvc.perform(post("/orders")
                        .header("X-User-Id", "1").header("X-Username", "alice")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"menuItemId\":1,\"quantity\":2}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions setStatus(long orderId, String newStatus) throws Exception {
        return mockMvc.perform(put("/internal/orders/{id}/status", orderId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + newStatus + "\"}"));
    }
}
