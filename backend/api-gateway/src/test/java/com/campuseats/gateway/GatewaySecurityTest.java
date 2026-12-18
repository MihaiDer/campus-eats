package com.campuseats.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Starts the real gateway (security, controllers, RestClient) and replaces auth-service and
 * order-service with a tiny fake HTTP server that records the requests it receives.
 */
@SpringBootTest
@Import(RedisTestcontainer.class)
@AutoConfigureMockMvc
class GatewaySecurityTest {

    static final String SECRET = "test-secret-that-is-at-least-32-bytes-long!";
    static final String ISSUER = "campuseats-auth";

    static final HttpServer fakeBackend = startFakeBackend();
    /** Headers of every request the fake backend received, keyed by path. */
    static final Map<String, List<com.sun.net.httpserver.Headers>> received = new ConcurrentHashMap<>();

    @Autowired
    MockMvc mockMvc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + fakeBackend.getAddress().getPort();
        registry.add("app.services.auth-url", () -> url);
        registry.add("app.services.order-url", () -> url);
        registry.add("app.services.analytics-url", () -> url);
        registry.add("app.jwt.secret", () -> SECRET);
    }

    @BeforeEach
    void clearRecordedRequests() {
        received.clear();
    }

    @AfterAll
    static void stopFakeBackend() {
        fakeBackend.stop(0);
    }

    // ---------- JWT validation ----------

    @Test
    void requestWithoutTokenIsRejectedAndNeverReachesTheBackend() throws Exception {
        mockMvc.perform(get("/api/menu"))
                .andExpect(status().isUnauthorized());
        assertThat(received).isEmpty();
    }

    @Test
    void validTokenIsAccepted() throws Exception {
        mockMvc.perform(get("/api/menu").header("Authorization", "Bearer " + token(SECRET, ISSUER, 3600)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Pizza Margherita"));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() throws Exception {
        String forged = token("an-attacker-secret-that-is-also-32-bytes!", ISSUER, 3600);
        mockMvc.perform(get("/api/menu").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
        assertThat(received).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        String expired = token(SECRET, ISSUER, -600); // expired 10 minutes ago (beyond the 60 s clock skew)
        mockMvc.perform(get("/api/menu").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() throws Exception {
        mockMvc.perform(get("/api/menu").header("Authorization", "Bearer " + token(SECRET, "someone-else", 3600)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenIsRejected() throws Exception {
        mockMvc.perform(get("/api/menu").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registerAndLoginAndHealthNeedNoToken() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    // ---------- spoofed identity headers ----------

    @Test
    void identityHeadersComeFromTheTokenNotFromTheClient() throws Exception {
        // alice (id 7) has a valid token but tries to pretend to be user 999 "mallory"
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + token(SECRET, ISSUER, 3600))
                        .header("X-User-Id", "999")
                        .header("X-Username", "mallory"))
                .andExpect(status().isOk());

        var headers = received.get("/orders").getFirst();
        assertThat(headers.get("X-User-Id")).containsExactly("7");
        assertThat(headers.get("X-Username")).containsExactly("alice");
    }

    @Test
    void spoofedHeadersWithoutTokenGiveNoAccess() throws Exception {
        mockMvc.perform(get("/api/orders").header("X-User-Id", "7").header("X-Username", "alice"))
                .andExpect(status().isUnauthorized());
        assertThat(received).isEmpty();
    }

    @Test
    void publicRoutesDoNotForwardClientIdentityHeaders() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", "999")
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk());

        assertThat(received.get("/auth/login").getFirst().containsKey("X-User-Id")).isFalse();
    }

    // ---------- internal endpoints ----------

    @Test
    void internalStatusEndpointIsNotReachableThroughTheGateway() throws Exception {
        // even with a valid token: the gateway has no route that forwards to /internal/**
        String token = "Bearer " + token(SECRET, ISSUER, 3600);
        for (String path : List.of("/internal/orders/1/status", "/api/internal/orders/1/status",
                "/api/orders/1/../../internal/orders/1/status")) {
            mockMvc.perform(put(path).header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"READY\"}"))
                    .andExpect(status().is4xxClientError());
        }
        assertThat(received).isEmpty();
    }

    // ---------- statistics (analytics-service) ----------

    @Test
    void statsNeedAToken() throws Exception {
        mockMvc.perform(get("/api/stats"))
                .andExpect(status().isUnauthorized());
        assertThat(received).isEmpty();
    }

    @Test
    void statsAreForwardedToAnalyticsService() throws Exception {
        mockMvc.perform(get("/api/stats").header("Authorization", "Bearer " + token(SECRET, ISSUER, 3600)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrders").value(3))
                .andExpect(jsonPath("$.ordersByStatus.READY").value(2))
                .andExpect(jsonPath("$.popularItems[0].name").value("Pizza Margherita"))
                .andExpect(jsonPath("$.popularItems[0].quantity").value(4));
        assertThat(received).containsKey("/stats");
    }

    // ---------- other gateway behaviour ----------

    @Test
    void downstreamErrorIsPassedThrough() throws Exception {
        mockMvc.perform(get("/api/orders/404").header("Authorization", "Bearer " + token(SECRET, ISSUER, 3600)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Order 404 not found"));
    }

    @Test
    void everyResponseNamesTheGatewayInstance() throws Exception {
        mockMvc.perform(get("/api/menu"))
                .andExpect(header().exists("X-Gateway-Instance"));
    }

    // ---------- helpers ----------

    /** Creates a token for user 7 "alice", like auth-service does. */
    static String token(String secret, String issuer, long secondsValid) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject("7")
                .claim("username", "alice")
                .issuedAt(now.minus(1, ChronoUnit.HOURS))
                .expiresAt(now.plusSeconds(secondsValid))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    /** A fake auth-service + order-service on a random free port. */
    static HttpServer startFakeBackend() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                received.computeIfAbsent(path, p -> new CopyOnWriteArrayList<>()).add(exchange.getRequestHeaders());
                switch (path) {
                    case "/menu" -> reply(exchange, 200, "[{\"id\":1,\"name\":\"Pizza Margherita\",\"price\":18.50}]");
                    case "/orders" -> reply(exchange, 200, "[]");
                    case "/stats" -> reply(exchange, 200, "{\"totalOrders\":3,\"ordersByStatus\":{\"PENDING\":1,\"PREPARING\":0,\"READY\":2},\"popularItems\":[{\"name\":\"Pizza Margherita\",\"quantity\":4}]}");
                    case "/orders/404" -> reply(exchange, 404,
                            "{\"status\":404,\"error\":\"Not Found\",\"message\":\"Order 404 not found\"}");
                    case "/auth/register" -> reply(exchange, 201, "{\"id\":7,\"username\":\"alice\"}");
                    case "/auth/login" -> reply(exchange, 200, "{\"token\":\"t\",\"username\":\"alice\"}");
                    default -> reply(exchange, 500, "{}");
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static void reply(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
