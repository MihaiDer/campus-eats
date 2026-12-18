package com.campuseats.order.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campuseats.order.dto.CreateOrderRequest;
import com.campuseats.order.dto.OrderLineRequest;
import com.campuseats.order.dto.OrderResponse;
import com.campuseats.order.entity.CustomerOrder;
import com.campuseats.order.entity.MenuItem;
import com.campuseats.order.exception.BadRequestException;
import com.campuseats.order.exception.NotFoundException;
import com.campuseats.order.repository.MenuItemRepository;
import com.campuseats.order.repository.OrderRepository;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final MenuItemRepository menuItemRepository;

    public OrderService(OrderRepository orderRepository, MenuItemRepository menuItemRepository) {
        this.orderRepository = orderRepository;
        this.menuItemRepository = menuItemRepository;
    }

    @Transactional
    public OrderResponse createOrder(Long userId, String username, CreateOrderRequest request) {
        CustomerOrder order = new CustomerOrder(userId, username);
        for (OrderLineRequest line : request.items()) {
            MenuItem menuItem = menuItemRepository.findById(line.menuItemId())
                    .filter(MenuItem::isAvailable)
                    .orElseThrow(() -> new BadRequestException("Unknown menu item " + line.menuItemId()));
            order.addItem(menuItem, line.quantity());
        }
        return OrderResponse.from(orderRepository.save(order));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getOrders(Long userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(OrderResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long userId, Long orderId) {
        // Another user's order gives 404, not 403, so ids of other users' orders are not revealed
        return orderRepository.findByIdAndUserId(orderId, userId)
                .map(OrderResponse::from)
                .orElseThrow(() -> new NotFoundException("Order " + orderId + " not found"));
    }
}
