package com.campuseats.order.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.campuseats.order.dto.OrderStatusMessage;
import com.campuseats.order.service.OrderStatusChangedEvent;

import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes every real status change to the Redis channel "order-status", but only AFTER the
 * transaction has committed. Every api-gateway replica subscribes to the channel and pushes the
 * message to the WebSocket sessions of that user.
 *
 * Redis is only for live notifications: if it is down, the status change is already saved, the
 * error is logged and the caller still gets its normal answer. The user sees the new status the
 * next time the frontend reloads the order list.
 */
@Component
public class OrderStatusRedisPublisher {

    public static final String CHANNEL = "order-status";

    private static final Logger log = LoggerFactory.getLogger(OrderStatusRedisPublisher.class);

    private final StringRedisTemplate redisTemplate;
    private final JsonMapper jsonMapper;

    public OrderStatusRedisPublisher(StringRedisTemplate redisTemplate, JsonMapper jsonMapper) {
        this.redisTemplate = redisTemplate;
        this.jsonMapper = jsonMapper;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStatusChanged(OrderStatusChangedEvent event) {
        var message = new OrderStatusMessage(event.orderId(), event.userId(), event.status(), event.changedAt());
        try {
            redisTemplate.convertAndSend(CHANNEL, jsonMapper.writeValueAsString(message));
            log.info("Redis: published order {} status {}", event.orderId(), event.status());
        } catch (RuntimeException e) {
            // Never let a Redis problem turn a committed status change into an error
            log.warn("Redis: could not publish order {} status {}: {}", event.orderId(), event.status(), e.toString());
        }
    }
}
