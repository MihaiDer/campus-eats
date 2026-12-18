package com.campuseats.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.campuseats.gateway.config.RedisConfig;

/**
 * Starts the real gateway on a random port with a real Redis and talks to /ws with raw STOMP frames,
 * exactly like a browser (or scripts/ws-demo) does.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(RedisTestcontainer.class)
class WebSocketTest {

    static final String SECRET = "test-secret-that-is-at-least-32-bytes-long!";
    static final String ALLOWED_ORIGIN = "http://localhost:3000";

    @LocalServerPort
    int port;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    SimpUserRegistry userRegistry;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.jwt.secret", () -> SECRET);
    }

    // ---------- handshake and CONNECT ----------

    @Test
    void handshakeFromAnotherOriginIsRejected() {
        assertThatThrownBy(() -> open("http://evil.example").session())
                .hasMessageContaining("403");
    }

    @Test
    void connectWithoutTokenIsRejected() throws Exception {
        StompClient client = open(ALLOWED_ORIGIN);
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\n\n");
        assertThat(client.nextFrame()).startsWith("ERROR");
        client.awaitClosed();
    }

    @Test
    void connectWithForgedTokenIsRejected() throws Exception {
        String forged = token("an-attacker-secret-that-is-also-32-bytes!", 7, "alice");
        StompClient client = open(ALLOWED_ORIGIN);
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer " + forged + "\n\n");
        assertThat(client.nextFrame()).startsWith("ERROR");
        client.awaitClosed();
    }

    @Test
    void connectWithValidTokenSucceeds() throws Exception {
        StompClient client = connect(7, "alice");
        assertThat(client.session().isOpen()).isTrue();
        client.close();
    }

    // ---------- SUBSCRIBE and SEND rules ----------

    @Test
    void subscribingToAnyOtherDestinationIsRejected() throws Exception {
        // another user's queue, the raw broker queue, a topic
        for (String destination : new String[] {"/user/8/queue/orders", "/queue/orders", "/topic/orders"}) {
            StompClient client = connect(7, "alice");
            client.send("SUBSCRIBE\nid:sub-0\ndestination:" + destination + "\n\n");
            assertThat(client.nextFrame()).as(destination).startsWith("ERROR");
            client.awaitClosed();
        }
    }

    @Test
    void clientSendFramesAreRejected() throws Exception {
        StompClient client = connect(7, "alice");
        client.send("SEND\ndestination:/app/orders\ncontent-type:application/json\n\n{\"status\":\"READY\"}");
        assertThat(client.nextFrame()).startsWith("ERROR");
        client.awaitClosed();
    }

    // ---------- Redis -> WebSocket fan-out ----------

    @Test
    void redisMessageReachesEverySessionOfTheOwnerAndNobodyElse() throws Exception {
        StompClient aliceTab1 = subscribe(connect(7, "alice"));
        StompClient aliceTab2 = subscribe(connect(7, "alice"));
        StompClient bob = subscribe(connect(8, "bob"));
        await().atMost(Duration.ofSeconds(5)).until(() ->
                userRegistry.getUser("7") != null && userRegistry.getUser("7").getSessions().size() == 2
                        && userRegistry.getUser("8") != null);
        Thread.sleep(300); // the SUBSCRIBE frames reach the broker asynchronously

        // what order-service publishes after a status change commits
        redisTemplate.convertAndSend(RedisConfig.ORDER_STATUS_CHANNEL,
                "{\"orderId\":42,\"userId\":7,\"status\":\"READY\",\"changedAt\":\"2026-12-18T12:00:07Z\"}");

        for (StompClient alice : new StompClient[] {aliceTab1, aliceTab2}) {
            String frame = alice.nextFrame();
            assertThat(frame).startsWith("MESSAGE").contains("destination:/user/queue/orders");
            String body = frame.substring(frame.indexOf("\n\n") + 2);
            // docs/PLAN.md section 5.4: { orderId, status, changedAt } (no userId)
            assertThat(body).isEqualTo("{\"orderId\":42,\"status\":\"READY\",\"changedAt\":\"2026-12-18T12:00:07Z\"}");
        }
        assertThat(bob.frames.poll(1, TimeUnit.SECONDS)).as("bob receives nothing").isNull();
    }

    @Test
    void unreadableRedisMessageIsIgnored() throws Exception {
        StompClient alice = subscribe(connect(7, "alice"));
        await().atMost(Duration.ofSeconds(5)).until(() -> userRegistry.getUser("7") != null);
        Thread.sleep(300);

        redisTemplate.convertAndSend(RedisConfig.ORDER_STATUS_CHANNEL, "not json");

        assertThat(alice.frames.poll(1, TimeUnit.SECONDS)).isNull();
        assertThat(alice.session().isOpen()).isTrue();
        alice.close();
    }

    // ---------- helpers ----------

    private StompClient connect(long userId, String username) throws Exception {
        StompClient client = open(ALLOWED_ORIGIN);
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer "
                + token(SECRET, userId, username) + "\n\n");
        assertThat(client.nextFrame()).startsWith("CONNECTED");
        return client;
    }

    private static StompClient subscribe(StompClient client) throws Exception {
        client.send("SUBSCRIBE\nid:sub-0\ndestination:/user/queue/orders\n\n");
        return client;
    }

    private StompClient open(String origin) {
        HttpHeaders headers = new HttpHeaders();
        headers.setOrigin(origin);
        StompClient client = new StompClient();
        client.sessionFuture = new StandardWebSocketClient()
                .execute(client, new WebSocketHttpHeaders(headers), URI.create("ws://localhost:" + port + "/ws"));
        return client;
    }

    static String token(String secret, long userId, String username) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("campuseats-auth")
                .subject(String.valueOf(userId))
                .claim("username", username)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    /** A minimal STOMP client: sends raw frames and queues every frame it receives. */
    static class StompClient extends TextWebSocketHandler {

        final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        volatile CloseStatus closeStatus;
        java.util.concurrent.CompletableFuture<WebSocketSession> sessionFuture;

        WebSocketSession session() throws Exception {
            return sessionFuture.get(5, TimeUnit.SECONDS);
        }

        void send(String frameWithoutNull) throws Exception {
            session().sendMessage(new TextMessage(frameWithoutNull + "\0"));
        }

        /** Next non-heartbeat frame, without the trailing NULL byte. */
        String nextFrame() throws InterruptedException {
            String frame = frames.poll(5, TimeUnit.SECONDS);
            assertThat(frame).as("a STOMP frame within 5 s").isNotNull();
            return frame;
        }

        void awaitClosed() {
            await().atMost(Duration.ofSeconds(5)).until(() -> closeStatus != null);
        }

        void close() throws Exception {
            session().close();
        }

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) {
            String payload = message.getPayload();
            if (!payload.isBlank()) { // "\n" is a heartbeat
                frames.add(payload.endsWith("\0") ? payload.substring(0, payload.length() - 1) : payload);
            }
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
            closeStatus = status;
        }
    }
}
