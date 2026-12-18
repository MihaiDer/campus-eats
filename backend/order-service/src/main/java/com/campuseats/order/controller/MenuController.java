package com.campuseats.order.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campuseats.order.dto.MenuItemResponse;
import com.campuseats.order.service.MenuService;

@RestController
public class MenuController {

    private final MenuService menuService;

    public MenuController(MenuService menuService) {
        this.menuService = menuService;
    }

    @GetMapping("/menu")
    public List<MenuItemResponse> getMenu() {
        return menuService.getMenu();
    }
}
