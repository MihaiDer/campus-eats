package com.campuseats.order.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campuseats.order.dto.MenuItemResponse;
import com.campuseats.order.repository.MenuItemRepository;

@Service
public class MenuService {

    private final MenuItemRepository menuItemRepository;

    public MenuService(MenuItemRepository menuItemRepository) {
        this.menuItemRepository = menuItemRepository;
    }

    @Transactional(readOnly = true)
    public List<MenuItemResponse> getMenu() {
        return menuItemRepository.findByAvailableTrueOrderByIdAsc().stream()
                .map(m -> new MenuItemResponse(m.getId(), m.getName(), m.getPrice()))
                .toList();
    }
}
