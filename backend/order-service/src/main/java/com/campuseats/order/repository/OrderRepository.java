package com.campuseats.order.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

import com.campuseats.order.entity.CustomerOrder;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {

    // Both queries filter by user id: this is how "users read only their own orders" is enforced
    List<CustomerOrder> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<CustomerOrder> findByIdAndUserId(Long id, Long userId);

    // SELECT ... FOR UPDATE: two status updates of the same order run one after the other,
    // so both cannot see the old status and both "change" it
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = :id")
    Optional<CustomerOrder> findByIdForUpdate(Long id);
}
