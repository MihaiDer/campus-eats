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
 * order-service WITHOUT Redis (nothing listens on localhost:1): placing an order and changing its
 * status must still work, because Redis only carries live notifications.
 */
@SpringBootTest(properties = {"spring.data.redis.host=localhost", "spring.data.redis.port=1"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, KafkaTestcontainer.class})
class RedisDownTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void statusChangeSucceedsAndIsSavedWhenRedisIsDown() throws Exception {
        String body = mockMvc.perform(post("/orders")
                        .header("X-User-Id", "1").header("X-Username", "alice")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"menuItemId\":1,\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(body, "$.id")).longValue();

        long start = System.nanoTime();
        mockMvc.perform(put("/internal/orders/{id}/status", orderId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PREPARING"));
        long millis = (System.nanoTime() - start) / 1_000_000;

        // the change is committed, and the failed publish did not hang the request
        mockMvc.perform(get("/orders/{id}", orderId).header("X-User-Id", "1"))
                .andExpect(jsonPath("$.status").value("PREPARING"));
        assertThat(millis).as("status update duration in ms").isLessThan(4_000);
    }
}
