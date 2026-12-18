package com.campuseats.gateway.client;

import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.campuseats.gateway.dto.CreateOrderRequest;
import com.campuseats.gateway.dto.CurrentUser;
import com.campuseats.gateway.dto.MenuItemResponse;
import com.campuseats.gateway.dto.OrderResponse;
import com.campuseats.gateway.dto.ReceiptResponse;

/**
 * HTTP client for order-service.
 *
 * Each call is a brand-new request built here: no header of the incoming client request is copied.
 * X-User-Id and X-Username are set only from the validated JWT (CurrentUser), so a client
 * cannot pretend to be someone else by sending these headers itself.
 */
@Component
public class OrderClient {

    static final String USER_ID = "X-User-Id";
    static final String USERNAME = "X-Username";

    private final RestClient restClient;

    public OrderClient(@Qualifier("orderRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public List<MenuItemResponse> getMenu() {
        return restClient.get().uri("/menu")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public OrderResponse createOrder(CurrentUser user, CreateOrderRequest request) {
        return restClient.post().uri("/orders")
                .headers(h -> addIdentity(h, user))
                .body(request)
                .retrieve()
                .body(OrderResponse.class);
    }

    public List<OrderResponse> getOrders(CurrentUser user) {
        return restClient.get().uri("/orders")
                .headers(h -> addIdentity(h, user))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public OrderResponse getOrder(CurrentUser user, Long orderId) {
        return restClient.get().uri("/orders/{id}", orderId)
                .headers(h -> addIdentity(h, user))
                .retrieve()
                .body(OrderResponse.class);
    }

    public ReceiptResponse getReceipt(CurrentUser user, Long orderId) {
        return restClient.get().uri("/orders/{id}/receipt", orderId)
                .headers(h -> addIdentity(h, user))
                .retrieve()
                .body(ReceiptResponse.class);
    }

    private static void addIdentity(HttpHeaders headers, CurrentUser user) {
        headers.set(USER_ID, String.valueOf(user.id()));
        headers.set(USERNAME, user.username());
    }
}
