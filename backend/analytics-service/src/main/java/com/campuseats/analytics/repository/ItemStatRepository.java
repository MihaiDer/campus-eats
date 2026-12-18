package com.campuseats.analytics.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.campuseats.analytics.entity.ItemStat;

public interface ItemStatRepository extends JpaRepository<ItemStat, String> {

    /** Adds the quantity to the item's total, creating the row the first time (Postgres upsert). */
    @Modifying
    @Query(value = """
            INSERT INTO item_stats (item_name, quantity_sold) VALUES (:itemName, :quantity)
            ON CONFLICT (item_name) DO UPDATE SET quantity_sold = item_stats.quantity_sold + EXCLUDED.quantity_sold""",
            nativeQuery = true)
    int addQuantity(String itemName, long quantity);

    List<ItemStat> findTop5ByOrderByQuantitySoldDescItemNameAsc();
}
