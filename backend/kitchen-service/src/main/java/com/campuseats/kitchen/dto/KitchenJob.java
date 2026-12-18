package com.campuseats.kitchen.dto;

import java.util.List;

/**
 * The RabbitMQ work job sent by order-service (docs/PLAN.md section 5.1).
 */
public record KitchenJob(Long orderId, List<Item> items) {

    public record Item(String name, int quantity) {
    }
}
