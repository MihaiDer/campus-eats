package com.campuseats.order.dto;

import java.util.List;

/**
 * The RabbitMQ work job sent to kitchen-service (docs/PLAN.md section 5.1).
 */
public record KitchenJob(Long orderId, List<Item> items) {

    public record Item(String name, int quantity) {
    }

    public static KitchenJob from(OrderResponse order) {
        return new KitchenJob(order.id(), order.items().stream()
                .map(i -> new Item(i.name(), i.quantity()))
                .toList());
    }
}
