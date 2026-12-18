package com.campuseats.gateway.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campuseats.gateway.client.OrderClient;
import com.campuseats.gateway.dto.MenuItemResponse;

@RestController
public class MenuController {

    private final OrderClient orderClient;

    public MenuController(OrderClient orderClient) {
        this.orderClient = orderClient;
    }

    @GetMapping("/api/menu")
    public List<MenuItemResponse> getMenu() {
        return orderClient.getMenu();
    }
}
