package com.campuseats.analytics.dto;

/**
 * Same values as in order-service. The declaration order matters: status may only move forward.
 */
public enum OrderStatus {
    PENDING,
    PREPARING,
    READY
}
