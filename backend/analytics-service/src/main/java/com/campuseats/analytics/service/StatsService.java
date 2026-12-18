package com.campuseats.analytics.service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campuseats.analytics.dto.OrderStatus;
import com.campuseats.analytics.dto.StatsResponse;
import com.campuseats.analytics.repository.ItemStatRepository;
import com.campuseats.analytics.repository.OrderStatusRepository;
import com.campuseats.analytics.repository.StatusCount;

@Service
public class StatsService {

    private final OrderStatusRepository orderStatusRepository;
    private final ItemStatRepository itemStatRepository;

    public StatsService(OrderStatusRepository orderStatusRepository, ItemStatRepository itemStatRepository) {
        this.orderStatusRepository = orderStatusRepository;
        this.itemStatRepository = itemStatRepository;
    }

    @Transactional(readOnly = true)
    public StatsResponse getStats() {
        // every status appears, with 0 if there is no order in it (EnumMap keeps PENDING, PREPARING, READY order)
        Map<OrderStatus, Long> byStatus = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) {
            byStatus.put(status, 0L);
        }
        for (StatusCount row : orderStatusRepository.countByStatus()) {
            byStatus.put(row.status(), row.count());
        }
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();

        List<StatsResponse.PopularItem> popular = itemStatRepository.findTop5ByOrderByQuantitySoldDescItemNameAsc()
                .stream()
                .map(i -> new StatsResponse.PopularItem(i.getItemName(), i.getQuantitySold()))
                .toList();
        return new StatsResponse(total, byStatus, popular);
    }
}
