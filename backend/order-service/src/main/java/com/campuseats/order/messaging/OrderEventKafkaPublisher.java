package com.campuseats.order.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.campuseats.order.config.KafkaConfig;
import com.campuseats.order.dto.OrderEventMessage;
import com.campuseats.order.service.OrderPlacedEvent;
import com.campuseats.order.service.OrderStatusChangedEvent;

import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes order events to the Kafka topic "order-events", but only AFTER the transaction has
 * committed, so analytics never hears about an order that was rolled back.
 *
 * Key = orderId: all events of one order go to the same partition, so they are read in order
 * (order.created before its order.status-changed events).
 *
 * Kafka must never break or slow down an order:
 * - send() is asynchronous; the result is only logged, the request does not wait for it.
 * - If Kafka is down, send() waits at most max.block.ms (1 s, application.yml) for the topic
 *   metadata, and a buffered record is given up after delivery.timeout.ms (10 s).
 * - Every error is caught and logged. The order is already saved, but the event is LOST:
 *   without a transactional outbox it is never sent again (docs/PLAN.md section 7).
 */
@Component
public class OrderEventKafkaPublisher {

    private static final Logger log = LoggerFactory.getLogger(OrderEventKafkaPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;

    public OrderEventKafkaPublisher(KafkaTemplate<String, String> kafkaTemplate, JsonMapper jsonMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
    }

    /**
     * Runs BEFORE KitchenJobPublisher (lower @Order value first). Otherwise the kitchen could already
     * report PREPARING while this send() is still waiting for topic metadata, and order.status-changed
     * would land in the partition before order.created (seen in the stage 4 test run). Once send()
     * has returned, the record is in the producer's buffer and keeps its place in the partition.
     */
    @Order(1)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPlaced(OrderPlacedEvent event) {
        publish(OrderEventMessage.created(event));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStatusChanged(OrderStatusChangedEvent event) {
        publish(OrderEventMessage.statusChanged(event));
    }

    private void publish(OrderEventMessage message) {
        String key = String.valueOf(message.orderId());
        try {
            String json = jsonMapper.writeValueAsString(message);
            kafkaTemplate.send(KafkaConfig.ORDER_EVENTS_TOPIC, key, json).whenComplete((result, error) -> {
                if (error == null) {
                    log.info("Kafka: sent {} for order {} (partition {}, offset {})", message.eventType(),
                            message.orderId(), result.getRecordMetadata().partition(),
                            result.getRecordMetadata().offset());
                } else {
                    logLost(message, error);
                }
            });
        } catch (RuntimeException e) {
            logLost(message, e);
        }
    }

    private static void logLost(OrderEventMessage message, Throwable error) {
        log.error("Kafka: event LOST (no outbox): {} {} for order {}: {}", message.eventType(), message.eventId(),
                message.orderId(), error.toString());
    }
}
