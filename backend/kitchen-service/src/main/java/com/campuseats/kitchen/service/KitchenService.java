package com.campuseats.kitchen.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.campuseats.kitchen.client.OrderClient;
import com.campuseats.kitchen.config.KitchenProperties;
import com.campuseats.kitchen.dto.KitchenJob;
import com.campuseats.kitchen.dto.OrderStatus;
import com.campuseats.kitchen.dto.OrderStatusResponse;

/**
 * Simulates cooking: PREPARING, wait, READY. Every step is safe to repeat, because order-service
 * ignores a status that is not later than the current one.
 */
@Service
public class KitchenService {

    private static final Logger log = LoggerFactory.getLogger(KitchenService.class);

    private final OrderClient orderClient;
    private final KitchenProperties properties;

    public KitchenService(OrderClient orderClient, KitchenProperties properties) {
        this.orderClient = orderClient;
        this.properties = properties;
    }

    public void prepare(KitchenJob job) {
        OrderStatusResponse order = orderClient.updateStatus(job.orderId(), OrderStatus.PREPARING);
        if (order.status() == OrderStatus.READY) {
            // A repeated job (e.g. redelivered by RabbitMQ) for an order that is already finished
            log.info("Order {} is already READY; nothing to do", job.orderId());
            return;
        }
        log.info("Preparing order {} ({} item lines)", job.orderId(), job.items() == null ? 0 : job.items().size());
        sleep();
        orderClient.updateStatus(job.orderId(), OrderStatus.READY);
        log.info("Order {} is READY", job.orderId());
    }

    private void sleep() {
        try {
            Thread.sleep(properties.preparationTime());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while preparing", e);
        }
    }
}
