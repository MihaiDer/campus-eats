package com.campuseats.order.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/**
 * An order placed by a user. Named CustomerOrder because ORDER is a reserved word in SQL and JPQL.
 */
@Entity
@Table(name = "orders")
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 50)
    private String username;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal total;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // Saving the order also saves its items (cascade)
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    protected CustomerOrder() {
        // required by JPA
    }

    public CustomerOrder(Long userId, String username) {
        this.userId = userId;
        this.username = username;
        this.status = OrderStatus.PENDING;
        this.total = BigDecimal.ZERO;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS); // Postgres stores microseconds
        this.updatedAt = this.createdAt;
    }

    public void addItem(MenuItem menuItem, int quantity) {
        items.add(new OrderItem(this, menuItem, quantity));
        total = total.add(menuItem.getPrice().multiply(BigDecimal.valueOf(quantity)));
    }

    /**
     * Status only moves forward (PENDING -> PREPARING -> READY; skipping a step is allowed).
     * Returns false and changes nothing if the new status is the current one or an earlier one.
     */
    public boolean advanceTo(OrderStatus newStatus) {
        if (newStatus.compareTo(status) <= 0) {
            return false;
        }
        this.status = newStatus;
        this.updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<OrderItem> getItems() {
        return items;
    }
}
