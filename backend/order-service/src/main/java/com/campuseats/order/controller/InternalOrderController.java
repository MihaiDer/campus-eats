package com.campuseats.order.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campuseats.order.dto.OrderResponse;
import com.campuseats.order.dto.UpdateStatusRequest;
import com.campuseats.order.service.OrderService;

import jakarta.validation.Valid;

/**
 * Service-to-service API, called only by kitchen-service on the Docker network.
 * The api-gateway has no route to /internal/**, so it cannot be reached from outside.
 */
@RestController
@RequestMapping("/internal/orders")
public class InternalOrderController {

    private final OrderService orderService;

    public InternalOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /** Forward-only: setting the current or an earlier status is a successful no-op (200). */
    @PutMapping("/{id}/status")
    public OrderResponse updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateStatusRequest request) {
        return orderService.updateStatus(id, request.status());
    }
}
