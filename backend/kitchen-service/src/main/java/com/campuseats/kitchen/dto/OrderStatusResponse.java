package com.campuseats.kitchen.dto;

/**
 * The part of order-service's OrderResponse the kitchen needs; other JSON fields are ignored.
 */
public record OrderStatusResponse(Long id, OrderStatus status) {
}
