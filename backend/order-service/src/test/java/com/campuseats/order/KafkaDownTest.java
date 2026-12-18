package com.campuseats.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

/**
 * order-service WITHOUT Kafka (nothing listens on localhost:1): placing an order and changing its
 * status must still succeed quickly. The events are lost (logged), because there is no outbox.
 */
@SpringBootTest(properties = {
        "spring.kafka.bootstrap-servers=localhost:1",
        "spring.kafka.admin.auto-create=false"})   // do not try to create the topic at startup
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, RedisTestcontainer.class})
class KafkaDownTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void orderAndStatusChangeSucceedQuicklyWhenKafkaIsDown() throws Exception {
        long start = System.nanoTime();
        String body = mockMvc.perform(post("/orders")
                        .header("X-User-Id", "1").header("X-Username", "alice")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"menuItemId\":1,\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long createMillis = (System.nanoTime() - start) / 1_000_000;
        long orderId = ((Number) JsonPath.read(body, "$.id")).longValue();

        start = System.nanoTime();
        mockMvc.perform(put("/internal/orders/{id}/status", orderId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isOk());
        long updateMillis = (System.nanoTime() - start) / 1_000_000;

        // both changes are committed
        mockMvc.perform(get("/orders/{id}", orderId).header("X-User-Id", "1"))
                .andExpect(jsonPath("$.status").value("PREPARING"));
        // max.block.ms is 1 s: the request waits at most about that long for Kafka
        assertThat(createMillis).as("create order duration in ms").isLessThan(3_000);
        assertThat(updateMillis).as("status update duration in ms").isLessThan(3_000);
    }
}
