package com.campuseats.order.service;

import java.time.Instant;

import com.campuseats.order.entity.OrderStatus;

/**
 * Spring application event (in memory) raised inside the transaction that really changes an
 * order's status. A no-op status update (same or earlier status) raises nothing.
 * Listeners with phase AFTER_COMMIT only see it once the new status is in the database.
 */
public record OrderStatusChangedEvent(Long orderId, Long userId, OrderStatus oldStatus, OrderStatus status,
                                      Instant changedAt) {
}
