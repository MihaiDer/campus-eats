package com.campuseats.gateway.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponse(Long id, String status, BigDecimal total, Instant createdAt,
                            List<OrderItemResponse> items) {
}
