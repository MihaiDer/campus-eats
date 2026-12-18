package com.campuseats.order.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Sent to receipt-function (docs/PLAN.md section 5.5). */
public record ReceiptRequest(Long orderId, String username, List<Item> items, BigDecimal total, Instant readyAt) {

    public record Item(String name, int quantity, BigDecimal unitPrice) {
    }
}
