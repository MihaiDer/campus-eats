package com.campuseats.order.service;

import com.campuseats.order.dto.OrderResponse;

/**
 * Spring application event (in memory, not a broker message) raised inside the transaction that
 * saves a new order. Listeners with phase AFTER_COMMIT only see it once the order is in the database.
 */
public record OrderPlacedEvent(OrderResponse order) {
}
