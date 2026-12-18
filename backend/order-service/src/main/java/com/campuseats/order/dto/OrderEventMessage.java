package com.campuseats.order.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.campuseats.order.entity.OrderStatus;
import com.campuseats.order.service.OrderPlacedEvent;
import com.campuseats.order.service.OrderStatusChangedEvent;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The JSON value of a record on the Kafka topic "order-events" (docs/PLAN.md section 5.2).
 * One shape for both event types; fields that do not apply to a type are left out of the JSON.
 *
 * eventId is a new random UUID per event: analytics-service uses it to ignore duplicate deliveries.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrderEventMessage(UUID eventId, String eventType, Long orderId, Long userId,
                                OrderStatus oldStatus, OrderStatus status,
                                List<Item> items, BigDecimal total, Instant occurredAt) {

    public static final String ORDER_CREATED = "order.created";
    public static final String ORDER_STATUS_CHANGED = "order.status-changed";

    public record Item(Long menuItemId, String name, int quantity, BigDecimal unitPrice) {
    }

    public static OrderEventMessage created(OrderPlacedEvent event) {
        OrderResponse order = event.order();
        List<Item> items = event.items().stream()
                .map(i -> new Item(i.menuItemId(), i.name(), i.quantity(), i.unitPrice()))
                .toList();
        return new OrderEventMessage(UUID.randomUUID(), ORDER_CREATED, order.id(), event.userId(),
                null, order.status(), items, order.total(), order.createdAt());
    }

    public static OrderEventMessage statusChanged(OrderStatusChangedEvent event) {
        return new OrderEventMessage(UUID.randomUUID(), ORDER_STATUS_CHANGED, event.orderId(), event.userId(),
                event.oldStatus(), event.status(), null, null, event.changedAt());
    }
}
