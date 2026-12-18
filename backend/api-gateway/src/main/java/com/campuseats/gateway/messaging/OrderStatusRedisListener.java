package com.campuseats.gateway.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

import com.campuseats.gateway.dto.OrderStatusMessage;
import com.campuseats.gateway.service.OrderNotificationService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives every message of the Redis channel "order-status" (the messaging equivalent of a
 * controller) and hands it to OrderNotificationService.
 */
@Component
public class OrderStatusRedisListener implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(OrderStatusRedisListener.class);

    private final JsonMapper jsonMapper;
    private final OrderNotificationService notificationService;

    public OrderStatusRedisListener(JsonMapper jsonMapper, OrderNotificationService notificationService) {
        this.jsonMapper = jsonMapper;
        this.notificationService = notificationService;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            OrderStatusMessage status = jsonMapper.readValue(message.getBody(), OrderStatusMessage.class);
            notificationService.notifyOwner(status);
        } catch (JacksonException e) {
            log.warn("Ignoring unreadable order-status message: {}", e.getOriginalMessage());
        }
    }
}
