package com.campuseats.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.campuseats.order.repository.ReceiptRepository;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;

/**
 * The receipt-function is replaced by a tiny HTTP server whose FIRST call fails.
 * READY still commits without a receipt; GET /orders/{id}/receipt then calls the function again,
 * saves and returns the receipt to the owner only.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, RedisTestcontainer.class, KafkaTestcontainer.class})
class ReceiptTest {

    static final AtomicInteger calls = new AtomicInteger();
    static final HttpServer fakeFunction = startFakeFunction();

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ReceiptRepository receiptRepository;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.receipt-function-url", () -> "http://localhost:" + fakeFunction.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        fakeFunction.stop(0);
    }

    @Test
    void failedFunctionKeepsOrderReadyAndGetRetriesForTheOwnerOnly() throws Exception {
        String body = mockMvc.perform(post("/orders").header("X-User-Id", "1").header("X-Username", "alice")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[{\"menuItemId\":1,\"quantity\":2}]}"))
                .andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(body, "$.id")).longValue();

        // not READY yet
        mockMvc.perform(get("/orders/{id}/receipt", orderId).header("X-User-Id", "1")).andExpect(status().isNotFound());

        // READY: the function's first call fails, the order still becomes READY, no receipt saved
        mockMvc.perform(put("/internal/orders/{id}/status", orderId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"READY\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY"));
        assertThat(calls.get()).isEqualTo(1);
        assertThat(receiptRepository.existsById(orderId)).isFalse();

        // another user: 404, and the function is not called
        mockMvc.perform(get("/orders/{id}/receipt", orderId).header("X-User-Id", "2")).andExpect(status().isNotFound());
        assertThat(calls.get()).isEqualTo(1);

        // owner: retried now, saved, returned; a second GET uses the stored receipt
        mockMvc.perform(get("/orders/{id}/receipt", orderId).header("X-User-Id", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptNumber").value("CE-2026-%06d".formatted(orderId)))
                .andExpect(jsonPath("$.total").value(37.0));
        mockMvc.perform(get("/orders/{id}/receipt", orderId).header("X-User-Id", "1")).andExpect(status().isOk());
        assertThat(calls.get()).isEqualTo(2);
        assertThat(receiptRepository.existsById(orderId)).isTrue();
    }

    static HttpServer startFakeFunction() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/2015-03-31/functions/function/invocations", exchange -> {
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                long orderId = ((Number) JsonPath.read(request, "$.orderId")).longValue();
                boolean fail = calls.incrementAndGet() == 1;
                String json = fail ? "{}" : """
                        {"receiptNumber":"CE-2026-%06d","orderId":%d,"issuedAt":"2026-12-18T12:00:07Z",
                         "lines":[{"name":"Pizza Margherita","quantity":2,"unitPrice":18.5,"lineTotal":37.0}],
                         "total":37.0,"text":"CampusEats receipt"}""".formatted(orderId, orderId);
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(fail ? 500 : 200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
