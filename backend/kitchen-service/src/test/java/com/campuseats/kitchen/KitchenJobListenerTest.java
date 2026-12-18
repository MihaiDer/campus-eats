package com.campuseats.kitchen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;

import com.campuseats.kitchen.config.RabbitConfig;
import com.campuseats.kitchen.messaging.KitchenJobListener;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Runs the real kitchen-service against a real RabbitMQ (Testcontainers, Docker must be running).
 * order-service is replaced by a small fake HTTP server that applies the same forward-only rule
 * and records every status call it receives.
 */
@SpringBootTest(properties = {
        "app.kitchen.preparation-time=200ms",
        "app.kitchen.retry-delay=300ms",
        "app.kitchen.max-attempts=3"
})
@Testcontainers
class KitchenJobListenerTest {

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4.4-management-alpine");

    /** Fake order-service: orders with id >= 900 always answer 500. */
    static final HttpServer fakeOrderService = startFakeOrderService();
    static final Map<Long, String> statusByOrder = new ConcurrentHashMap<>();
    /** Every status call received, e.g. "1:PREPARING". */
    static final List<String> calls = new CopyOnWriteArrayList<>();

    @Autowired
    RabbitTemplate rabbitTemplate;

    @Autowired
    AmqpAdmin amqpAdmin;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.kitchen.order-service-url",
                () -> "http://localhost:" + fakeOrderService.getAddress().getPort());
    }

    @BeforeEach
    void reset() {
        calls.clear();
        statusByOrder.clear();
        amqpAdmin.purgeQueue(RabbitConfig.DEAD_LETTER_QUEUE, false);
    }

    @AfterAll
    static void stopFakeOrderService() {
        fakeOrderService.stop(0);
    }

    @Test
    void normalFlowSetsPreparingThenReadyAndAcksTheJob() {
        statusByOrder.put(1L, "PENDING");

        sendJob("{\"orderId\":1,\"items\":[{\"name\":\"Pizza Margherita\",\"quantity\":2}]}");

        await().atMost(Duration.ofSeconds(10)).until(() -> "READY".equals(statusByOrder.get(1L)));
        assertThat(callsFor(1)).containsExactly("1:PREPARING", "1:READY");
        assertThatQueuesAreEmpty();
    }

    @Test
    void duplicateJobDoesNotChangeAReadyOrder() {
        statusByOrder.put(2L, "PENDING");
        String job = "{\"orderId\":2,\"items\":[{\"name\":\"Soup\",\"quantity\":1}]}";

        sendJob(job);
        await().atMost(Duration.ofSeconds(10)).until(() -> "READY".equals(statusByOrder.get(2L)));

        // the same job again, like a RabbitMQ redelivery
        sendJob(job);
        await().atMost(Duration.ofSeconds(10)).until(() -> callsFor(2).size() == 3);

        // the second run only asked for PREPARING, saw READY and stopped; the order stays READY
        assertThat(callsFor(2)).containsExactly("2:PREPARING", "2:READY", "2:PREPARING");
        assertThat(statusByOrder.get(2L)).isEqualTo("READY");
        assertThatQueuesAreEmpty();
    }

    @Test
    void jobThatKeepsFailingIsTriedThreeTimesThenDeadLettered() {
        sendJob("{\"orderId\":900,\"items\":[]}");

        Message dead = rabbitTemplate.receive(RabbitConfig.DEAD_LETTER_QUEUE, 15_000);

        assertThat(dead).as("message in the dead-letter queue").isNotNull();
        assertThat(callsFor(900)).containsExactly("900:PREPARING", "900:PREPARING", "900:PREPARING");
        assertThat((Object) dead.getMessageProperties().getHeader(KitchenJobListener.ATTEMPT_HEADER)).isEqualTo(3);
        assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).contains("\"orderId\":900");
        assertThatQueuesAreEmpty();
    }

    @Test
    void unreadableJobGoesStraightToTheDeadLetterQueue() {
        sendJob("this is not JSON");

        Message dead = rabbitTemplate.receive(RabbitConfig.DEAD_LETTER_QUEUE, 10_000);

        assertThat(dead).isNotNull();
        assertThat(calls).isEmpty();
    }

    // ---------- the original is acked only after RabbitMQ confirms the retry copy ----------

    @Test
    void whenTheBrokerNacksTheRetryCopyTheOriginalIsDeadLetteredNotLost() throws Exception {
        // A policy makes the retry queue refuse every new message: RabbitMQ answers the publish with a nack
        exec("rabbitmqctl", "set_policy", "--apply-to", "queues", "retry-queue-full",
                "^kitchen\\.orders\\.retry$", "{\"max-length\":0,\"overflow\":\"reject-publish\"}");
        try {
            sendJob("{\"orderId\":901,\"items\":[]}");

            Message dead = rabbitTemplate.receive(RabbitConfig.DEAD_LETTER_QUEUE, 10_000);

            assertThat(dead).as("original kept in the dead-letter queue").isNotNull();
            assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).contains("\"orderId\":901");
            // the original (attempt 1, no header), not a copy
            assertThat((Object) dead.getMessageProperties().getHeader(KitchenJobListener.ATTEMPT_HEADER)).isNull();
            assertNoFurtherAttempts(901);
        } finally {
            exec("rabbitmqctl", "clear_policy", "retry-queue-full");
        }
    }

    @Test
    void whenTheRetryCopyIsUnroutableTheOriginalIsDeadLetteredNotLost() throws Exception {
        // Without this binding the copy reaches no queue; RabbitMQ acks it but returns it (mandatory)
        Binding retryBinding = new Binding(RabbitConfig.RETRY_QUEUE, Binding.DestinationType.QUEUE,
                RabbitConfig.EXCHANGE, RabbitConfig.RETRY_ROUTING_KEY, null);
        amqpAdmin.removeBinding(retryBinding);
        try {
            sendJob("{\"orderId\":902,\"items\":[]}");

            Message dead = rabbitTemplate.receive(RabbitConfig.DEAD_LETTER_QUEUE, 10_000);

            assertThat(dead).as("original kept in the dead-letter queue").isNotNull();
            assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).contains("\"orderId\":902");
            assertThat((Object) dead.getMessageProperties().getHeader(KitchenJobListener.ATTEMPT_HEADER)).isNull();
            assertNoFurtherAttempts(902);
        } finally {
            amqpAdmin.declareBinding(retryBinding);
        }
    }

    // ---------- helpers ----------

    /** Only one attempt was made and nothing is left waiting in the queues. */
    private void assertNoFurtherAttempts(long orderId) throws InterruptedException {
        Thread.sleep(1_000); // longer than the retry delay: a copy, if any, would be back by now
        assertThat(callsFor(orderId)).containsExactly(orderId + ":PREPARING");
        assertThatQueuesAreEmpty();
    }

    private static void exec(String... command) throws Exception {
        var result = rabbit.execInContainer(command);
        assertThat(result.getExitCode()).as(result.getStderr()).isZero();
    }

    /** Sends JSON the way order-service does (content type application/json). */
    private void sendJob(String json) {
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .build();
        rabbitTemplate.send(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING_KEY, message);
    }

    private static List<String> callsFor(long orderId) {
        return calls.stream().filter(c -> c.startsWith(orderId + ":")).toList();
    }

    private void assertThatQueuesAreEmpty() {
        assertThat(amqpAdmin.getQueueInfo(RabbitConfig.QUEUE).getMessageCount()).isZero();
        assertThat(amqpAdmin.getQueueInfo(RabbitConfig.RETRY_QUEUE).getMessageCount()).isZero();
    }

    private static final Pattern PATH = Pattern.compile("/internal/orders/(\\d+)/status");
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"(\\w+)\"");
    private static final List<String> ORDER = List.of("PENDING", "PREPARING", "READY");

    static HttpServer startFakeOrderService() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                Matcher path = PATH.matcher(exchange.getRequestURI().getPath());
                if (!"PUT".equals(exchange.getRequestMethod()) || !path.matches()) {
                    reply(exchange, 404, "{}");
                    return;
                }
                long orderId = Long.parseLong(path.group(1));
                String requested = readStatus(exchange.getRequestBody());
                calls.add(orderId + ":" + requested);
                if (orderId >= 900) {
                    reply(exchange, 500, "{\"status\":500,\"error\":\"Internal Server Error\"}");
                    return;
                }
                // forward-only, like order-service: a status that is not later changes nothing
                String current = statusByOrder.getOrDefault(orderId, "PENDING");
                if (ORDER.indexOf(requested) > ORDER.indexOf(current)) {
                    current = requested;
                    statusByOrder.put(orderId, current);
                }
                reply(exchange, 200, "{\"id\":" + orderId + ",\"status\":\"" + current + "\",\"total\":1.00}");
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static String readStatus(InputStream body) throws IOException {
        Matcher m = STATUS.matcher(new String(body.readAllBytes(), StandardCharsets.UTF_8));
        return m.find() ? m.group(1) : "?";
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
