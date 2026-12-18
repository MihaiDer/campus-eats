package com.campuseats.analytics.service;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campuseats.analytics.dto.OrderEvent;
import com.campuseats.analytics.entity.OrderStatusRecord;
import com.campuseats.analytics.exception.InvalidEventException;
import com.campuseats.analytics.repository.ItemStatRepository;
import com.campuseats.analytics.repository.OrderStatusRepository;
import com.campuseats.analytics.repository.ProcessedEventRepository;

/**
 * Applies one order event to the statistics, in ONE database transaction (docs/PLAN.md section 5.2):
 * 1. a duplicate event (eventId already in processed_events) changes nothing;
 * 2. order.created stores the order's status and adds the item quantities;
 * 3. order.status-changed moves the stored status forward, never backwards.
 * If anything fails, the whole transaction rolls back (including the processed_events row), so the
 * event can be retried safely.
 */
@Service
public class OrderEventService {

    private static final Logger log = LoggerFactory.getLogger(OrderEventService.class);

    private final ProcessedEventRepository processedEventRepository;
    private final OrderStatusRepository orderStatusRepository;
    private final ItemStatRepository itemStatRepository;

    public OrderEventService(ProcessedEventRepository processedEventRepository,
                             OrderStatusRepository orderStatusRepository, ItemStatRepository itemStatRepository) {
        this.processedEventRepository = processedEventRepository;
        this.orderStatusRepository = orderStatusRepository;
        this.itemStatRepository = itemStatRepository;
    }

    /** Returns true if the event was applied, false if it was a duplicate. */
    @Transactional
    public boolean apply(OrderEvent event) {
        validate(event);
        if (processedEventRepository.insertIfAbsent(event.eventId(), Instant.now()) == 0) {
            log.info("Duplicate event {} ({} for order {}) ignored", event.eventId(), event.eventType(),
                    event.orderId());
            return false;
        }
        if (OrderEvent.ORDER_CREATED.equals(event.eventType())) {
            for (OrderEvent.Item item : event.items()) {
                itemStatRepository.addQuantity(item.name(), item.quantity());
            }
        }
        updateStatus(event);
        return true;
    }

    /**
     * Stores the order's status if it is new, otherwise only moves it forward.
     * (Both event types do this: if order.created was lost, the first status change still counts the order.)
     */
    private void updateStatus(OrderEvent event) {
        OrderStatusRecord current = orderStatusRepository.findById(event.orderId()).orElse(null);
        if (current == null) {
            orderStatusRepository.save(new OrderStatusRecord(event.orderId(), event.status(), event.occurredAt()));
            log.info("Order {}: {} ({})", event.orderId(), event.status(), event.eventType());
        } else if (current.advanceTo(event.status(), event.occurredAt())) {
            log.info("Order {}: -> {} ({})", event.orderId(), event.status(), event.eventType());
        } else {
            log.info("Order {} is already {}; {} with status {} does not move it backwards",
                    event.orderId(), current.getStatus(), event.eventType(), event.status());
        }
    }

    private static void validate(OrderEvent event) {
        if (event.eventId() == null || event.orderId() == null || event.status() == null
                || event.occurredAt() == null) {
            throw new InvalidEventException("eventId, orderId, status and occurredAt are required");
        }
        switch (event.eventType()) {
            case OrderEvent.ORDER_STATUS_CHANGED -> { }
            case OrderEvent.ORDER_CREATED -> {
                if (event.items() == null || event.items().isEmpty()) {
                    throw new InvalidEventException("order.created needs at least one item");
                }
                for (OrderEvent.Item item : event.items()) {
                    if (item.name() == null || item.name().isBlank() || item.name().length() > 100
                            || item.quantity() == null || item.quantity() <= 0) {
                        throw new InvalidEventException("invalid item " + item);
                    }
                }
            }
            case null, default -> throw new InvalidEventException("unknown eventType " + event.eventType());
        }
    }
}
