package com.campuseats.gateway.dto;

import java.time.Instant;

/** What the browser receives on /user/queue/orders (the userId is not needed there). */
public record OrderStatusNotification(Long orderId, String status, Instant changedAt) {

    public static OrderStatusNotification from(OrderStatusMessage message) {
        return new OrderStatusNotification(message.orderId(), message.status(), message.changedAt());
    }
}
