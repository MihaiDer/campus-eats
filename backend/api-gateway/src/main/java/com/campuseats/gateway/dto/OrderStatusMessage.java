package com.campuseats.gateway.dto;

import java.time.Instant;

/** JSON received from the Redis channel "order-status" (published by order-service). */
public record OrderStatusMessage(Long orderId, Long userId, String status, Instant changedAt) {
}
