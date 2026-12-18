package com.campuseats.kitchen.client;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.campuseats.kitchen.dto.OrderStatus;
import com.campuseats.kitchen.dto.OrderStatusResponse;
import com.campuseats.kitchen.dto.UpdateStatusRequest;

/**
 * HTTP client for order-service's internal status endpoint.
 * Any error (4xx, 5xx, timeout, connection refused) is thrown as an exception.
 */
@Component
public class OrderClient {

    private final RestClient restClient;

    public OrderClient(RestClient orderRestClient) {
        this.restClient = orderRestClient;
    }

    /** Returns the order after the update. Forward-only: the returned status may be later than asked. */
    public OrderStatusResponse updateStatus(Long orderId, OrderStatus status) {
        return restClient.put().uri("/internal/orders/{id}/status", orderId)
                .body(new UpdateStatusRequest(status))
                .retrieve()
                .body(OrderStatusResponse.class);
    }
}
