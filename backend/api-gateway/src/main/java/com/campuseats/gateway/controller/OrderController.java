package com.campuseats.gateway.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.campuseats.gateway.client.OrderClient;
import com.campuseats.gateway.dto.CreateOrderRequest;
import com.campuseats.gateway.dto.CurrentUser;
import com.campuseats.gateway.dto.OrderResponse;
import com.campuseats.gateway.dto.ReceiptResponse;

/**
 * Requires a valid JWT. The user is read from the token (@AuthenticationPrincipal Jwt),
 * never from request headers.
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderClient orderClient;

    public OrderController(OrderClient orderClient) {
        this.orderClient = orderClient;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse createOrder(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateOrderRequest request) {
        return orderClient.createOrder(CurrentUser.from(jwt), request);
    }

    @GetMapping
    public List<OrderResponse> getOrders(@AuthenticationPrincipal Jwt jwt) {
        return orderClient.getOrders(CurrentUser.from(jwt));
    }

    @GetMapping("/{id}")
    public OrderResponse getOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return orderClient.getOrder(CurrentUser.from(jwt), id);
    }

    /** Only the owner's receipt: the user id comes from the token. */
    @GetMapping("/{id}/receipt")
    public ReceiptResponse getReceipt(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return orderClient.getReceipt(CurrentUser.from(jwt), id);
    }
}
