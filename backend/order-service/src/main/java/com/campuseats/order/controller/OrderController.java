package com.campuseats.order.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.campuseats.order.dto.CreateOrderRequest;
import com.campuseats.order.dto.OrderResponse;
import com.campuseats.order.service.OrderService;
import com.campuseats.order.service.ReceiptService;
import com.campuseats.order.dto.ReceiptResponse;

import jakarta.validation.Valid;

/**
 * Internal API, called only by the api-gateway. The gateway sets X-User-Id and X-Username
 * from the validated JWT; this service is not reachable from outside the Docker network.
 */
@RestController
@RequestMapping("/orders")
public class OrderController {

    static final String USER_ID = "X-User-Id";
    static final String USERNAME = "X-Username";

    private final OrderService orderService;
    private final ReceiptService receiptService;

    public OrderController(OrderService orderService, ReceiptService receiptService) {
        this.receiptService = receiptService;
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse createOrder(@RequestHeader(USER_ID) Long userId,
                                     @RequestHeader(USERNAME) String username,
                                     @Valid @RequestBody CreateOrderRequest request) {
        return orderService.createOrder(userId, username, request);
    }

    @GetMapping
    public List<OrderResponse> getOrders(@RequestHeader(USER_ID) Long userId) {
        return orderService.getOrders(userId);
    }

    @GetMapping("/{id}")
    public OrderResponse getOrder(@RequestHeader(USER_ID) Long userId, @PathVariable Long id) {
        return orderService.getOrder(userId, id);
    }

    /** Only the owner can read it (404 otherwise); 404 if not READY; 503 if the function fails. */
    @GetMapping("/{id}/receipt")
    public ReceiptResponse getReceipt(@RequestHeader(USER_ID) Long userId, @PathVariable Long id) {
        return receiptService.getReceipt(userId, id);
    }
}
