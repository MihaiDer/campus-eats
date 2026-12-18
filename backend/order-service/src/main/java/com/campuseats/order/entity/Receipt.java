package com.campuseats.order.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The receipt of a READY order, as returned by receipt-function (stored as JSON text). */
@Entity
@Table(name = "receipts")
public class Receipt {

    @Id
    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "receipt_number", nullable = false, length = 30)
    private String receiptNumber;

    @Column(nullable = false)
    private String content;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Receipt() {
        // required by JPA
    }

    public Receipt(Long orderId, String receiptNumber, String content, Instant createdAt) {
        this.orderId = orderId;
        this.receiptNumber = receiptNumber;
        this.content = content;
        this.createdAt = createdAt;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getContent() {
        return content;
    }
}
