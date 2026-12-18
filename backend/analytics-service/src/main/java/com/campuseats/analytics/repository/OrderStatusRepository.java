package com.campuseats.analytics.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.campuseats.analytics.entity.OrderStatusRecord;

public interface OrderStatusRepository extends JpaRepository<OrderStatusRecord, Long> {

    @Query("select new com.campuseats.analytics.repository.StatusCount(o.status, count(o)) "
            + "from OrderStatusRecord o group by o.status")
    List<StatusCount> countByStatus();
}
