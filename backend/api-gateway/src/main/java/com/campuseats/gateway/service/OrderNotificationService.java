package com.campuseats.gateway.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import com.campuseats.gateway.dto.OrderStatusMessage;
import com.campuseats.gateway.dto.OrderStatusNotification;

/**
 * Pushes an order status change to the WebSocket sessions of the order's owner.
 *
 * convertAndSendToUser(userId, "/queue/orders", ...) reaches only the sessions whose user
 * (set from the JWT on CONNECT) is that user id, and only those connected to THIS replica.
 * Other users never receive it; if the owner is not connected here, nothing is sent.
 */
@Service
public class OrderNotificationService {

    private static final Logger log = LoggerFactory.getLogger(OrderNotificationService.class);

    private final SimpMessagingTemplate messagingTemplate;

    public OrderNotificationService(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void notifyOwner(OrderStatusMessage message) {
        if (message.userId() == null || message.orderId() == null) {
            log.warn("Ignoring order-status message without userId/orderId: {}", message);
            return;
        }
        log.info("Order {} is {}: notifying user {}", message.orderId(), message.status(), message.userId());
        messagingTemplate.convertAndSendToUser(String.valueOf(message.userId()), "/queue/orders",
                OrderStatusNotification.from(message));
    }
}
