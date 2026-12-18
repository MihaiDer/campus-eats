package com.campuseats.gateway.dto;

import java.util.List;

public record CreateOrderRequest(List<OrderLineRequest> items) {
}
