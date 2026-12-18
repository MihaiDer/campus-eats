package com.campuseats.order.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.campuseats.order.entity.Receipt;

public interface ReceiptRepository extends JpaRepository<Receipt, Long> {
}
