package com.campuseats.gateway.dto;

import java.math.BigDecimal;
import java.util.List;

public record ReceiptResponse(String receiptNumber, Long orderId, String issuedAt, List<Line> lines,
                              BigDecimal total, String text) {

    public record Line(String name, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
    }
}
