package com.campuseats.order.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.campuseats.order.entity.MenuItem;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    List<MenuItem> findByAvailableTrueOrderByIdAsc();
}
