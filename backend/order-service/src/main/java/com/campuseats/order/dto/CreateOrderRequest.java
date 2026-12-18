package com.campuseats.order.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public record CreateOrderRequest(
        @NotEmpty
        @Size(max = 20)
        List<@Valid OrderLineRequest> items) {
}
