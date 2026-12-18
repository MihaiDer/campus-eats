package com.campuseats.analytics.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * How many of one menu item were ordered in total (table item_stats).
 * Rows are added to with ItemStatRepository.addQuantity.
 */
@Entity
@Table(name = "item_stats")
public class ItemStat {

    @Id
    @Column(name = "item_name", length = 100)
    private String itemName;

    @Column(name = "quantity_sold", nullable = false)
    private long quantitySold;

    protected ItemStat() {
        // required by JPA
    }

    public String getItemName() {
        return itemName;
    }

    public long getQuantitySold() {
        return quantitySold;
    }
}
