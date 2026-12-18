package com.campuseats.order.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.campuseats.order.entity.CustomerOrder;
import com.campuseats.order.entity.OrderStatus;

public record OrderResponse(Long id, OrderStatus status, BigDecimal total, Instant createdAt,
                            List<OrderItemResponse> items) {

    /** Converts the JPA entity into the DTO that leaves the service. */
    public static OrderResponse from(CustomerOrder order) {
        List<OrderItemResponse> items = order.getItems().stream()
                .map(i -> new OrderItemResponse(i.getItemName(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderResponse(order.getId(), order.getStatus(), order.getTotal(), order.getCreatedAt(), items);
    }
}
