package com.campuseats.gateway.dto;

public record OrderLineRequest(Long menuItemId, int quantity) {
}
