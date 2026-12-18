package com.campuseats.order.entity;

/**
 * The life cycle of an order. The declaration order matters: status may only move forward.
 */
public enum OrderStatus {
    PENDING,
    PREPARING,
    READY
}
