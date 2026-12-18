package com.campuseats.order;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

/**
 * Runs order-service against a real PostgreSQL (Testcontainers, so Docker must be running)
 * and checks that a user can only see their own orders.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class OrderOwnershipTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");

    @Autowired
    MockMvc mockMvc;

    @Test
    void userSeesOwnOrderButNotOrdersOfOthers() throws Exception {
        long orderId = createOrderAs(1L, "alice");

        // the owner can read it
        mockMvc.perform(get("/orders/{id}", orderId).header("X-User-Id", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.total").value(37.0))
                .andExpect(jsonPath("$.items[0].name").value("Pizza Margherita"));

        // another user gets 404, as if the order did not exist
        mockMvc.perform(get("/orders/{id}", orderId).header("X-User-Id", "2"))
                .andExpect(status().isNotFound());

        // and does not see it in their list
        mockMvc.perform(get("/orders").header("X-User-Id", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void listContainsOnlyTheCallersOrders() throws Exception {
        createOrderAs(10L, "carol");
        createOrderAs(10L, "carol");
        createOrderAs(11L, "dave");

        mockMvc.perform(get("/orders").header("X-User-Id", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void requestWithoutIdentityHeaderIsRejected() throws Exception {
        mockMvc.perform(get("/orders"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownMenuItemIsRejected() throws Exception {
        mockMvc.perform(post("/orders")
                        .header("X-User-Id", "1").header("X-Username", "alice")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"menuItemId\":9999,\"quantity\":1}]}"))
                .andExpect(status().isBadRequest());
    }

    private long createOrderAs(long userId, String username) throws Exception {
        String body = mockMvc.perform(post("/orders")
                        .header("X-User-Id", String.valueOf(userId))
                        .header("X-Username", username)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"menuItemId\":1,\"quantity\":2}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }
}
