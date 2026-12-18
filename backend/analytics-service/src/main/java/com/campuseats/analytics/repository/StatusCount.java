package com.campuseats.analytics.repository;

import com.campuseats.analytics.dto.OrderStatus;

/** One row of OrderStatusRepository.countByStatus(). */
public record StatusCount(OrderStatus status, Long count) {
}
