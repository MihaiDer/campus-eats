package com.campuseats.order.service;

import java.math.BigDecimal;
import java.util.List;

import com.campuseats.order.dto.OrderResponse;

/**
 * Spring application event (in memory, not a broker message) raised inside the transaction that
 * saves a new order. Listeners with phase AFTER_COMMIT only see it once the order is in the database.
 *
 * order:  what the API returned (used for the RabbitMQ kitchen job)
 * userId, items: extra data for the Kafka event, which also carries the owner and the menu item ids
 */
public record OrderPlacedEvent(OrderResponse order, Long userId, List<Item> items) {

    public record Item(Long menuItemId, String name, int quantity, BigDecimal unitPrice) {
    }
}
