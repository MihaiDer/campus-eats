package com.campuseats.analytics.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.campuseats.analytics.dto.OrderStatus;

/**
 * The latest known status of one order (table order_status).
 */
@Entity
@Table(name = "order_status")
public class OrderStatusRecord {

    @Id
    @Column(name = "order_id")
    private Long orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OrderStatusRecord() {
        // required by JPA
    }

    public OrderStatusRecord(Long orderId, OrderStatus status, Instant updatedAt) {
        this.orderId = orderId;
        this.status = status;
        this.updatedAt = updatedAt;
    }

    /**
     * Status only moves forward. Returns false and changes nothing for the current or an earlier status.
     */
    public boolean advanceTo(OrderStatus newStatus, Instant at) {
        if (newStatus.compareTo(status) <= 0) {
            return false;
        }
        this.status = newStatus;
        this.updatedAt = at;
        return true;
    }

    public Long getOrderId() {
        return orderId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
