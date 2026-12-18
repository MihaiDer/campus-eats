package com.campuseats.order.dto;

import java.time.Instant;

import com.campuseats.order.entity.OrderStatus;

/**
 * JSON published on the Redis channel "order-status" (docs/PLAN.md section 5.3).
 * userId tells every api-gateway replica which user's WebSocket sessions should get it.
 */
public record OrderStatusMessage(Long orderId, Long userId, OrderStatus status, Instant changedAt) {
}
