package com.campuseats.gateway.dto;

import java.math.BigDecimal;

public record MenuItemResponse(Long id, String name, BigDecimal price) {
}
