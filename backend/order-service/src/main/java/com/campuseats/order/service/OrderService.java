package com.campuseats.order.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campuseats.order.dto.CreateOrderRequest;
import com.campuseats.order.dto.OrderLineRequest;
import com.campuseats.order.dto.OrderResponse;
import com.campuseats.order.entity.CustomerOrder;
import com.campuseats.order.entity.MenuItem;
import com.campuseats.order.entity.OrderStatus;
import com.campuseats.order.exception.BadRequestException;
import com.campuseats.order.exception.NotFoundException;
import com.campuseats.order.repository.MenuItemRepository;
import com.campuseats.order.repository.OrderRepository;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final MenuItemRepository menuItemRepository;
    private final ApplicationEventPublisher events;

    public OrderService(OrderRepository orderRepository, MenuItemRepository menuItemRepository,
                        ApplicationEventPublisher events) {
        this.orderRepository = orderRepository;
        this.menuItemRepository = menuItemRepository;
        this.events = events;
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
        CustomerOrder saved = orderRepository.save(order);
        OrderResponse created = OrderResponse.from(saved);
        List<OrderPlacedEvent.Item> items = saved.getItems().stream()
                .map(i -> new OrderPlacedEvent.Item(i.getMenuItemId(), i.getItemName(), i.getQuantity(),
                        i.getUnitPrice()))
                .toList();
        // Handled by KitchenJobPublisher (RabbitMQ) and OrderEventKafkaPublisher (Kafka)
        // only after this transaction commits
        events.publishEvent(new OrderPlacedEvent(created, saved.getUserId(), items));
        return created;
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

    /**
     * Called by kitchen-service. Status only moves forward; repeating the current status or an
     * earlier one changes nothing and still succeeds. This makes a redelivered RabbitMQ job harmless.
     */
    @Transactional
    public OrderResponse updateStatus(Long orderId, OrderStatus newStatus) {
        CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new NotFoundException("Order " + orderId + " not found"));
        OrderStatus oldStatus = order.getStatus();
        if (order.advanceTo(newStatus)) {
            log.info("Order {} status {} -> {}", orderId, oldStatus, newStatus);
            // Handled by OrderStatusRedisPublisher (Redis) and OrderEventKafkaPublisher (Kafka)
            // only after this transaction commits
            events.publishEvent(new OrderStatusChangedEvent(order.getId(), order.getUserId(), oldStatus,
                    order.getStatus(), order.getUpdatedAt()));
        } else {
            log.info("Order {} is already {}; ignoring {}", orderId, oldStatus, newStatus);
        }
        return OrderResponse.from(order);
    }
}
