package com.campuseats.order.dto;

import com.campuseats.order.entity.OrderStatus;

import jakarta.validation.constraints.NotNull;

public record UpdateStatusRequest(@NotNull OrderStatus status) {
}
