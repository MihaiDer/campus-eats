package com.campuseats.order.dto;

import java.math.BigDecimal;
import java.util.List;

/** Returned by receipt-function and by GET /orders/{id}/receipt. */
public record ReceiptResponse(String receiptNumber, Long orderId, String issuedAt, List<Line> lines,
                              BigDecimal total, String text) {

    public record Line(String name, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
    }
}
