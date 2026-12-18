package com.campuseats.analytics.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.campuseats.analytics.entity.ProcessedEvent;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, UUID> {

    /**
     * Remembers the event id. Returns 1 the first time and 0 if the id is already there (a duplicate).
     * Done by the database in one statement, so even two consumers racing on the same event
     * cannot both get 1.
     */
    @Modifying
    @Query(value = """
            INSERT INTO processed_events (event_id, processed_at) VALUES (:eventId, :processedAt)
            ON CONFLICT (event_id) DO NOTHING""", nativeQuery = true)
    int insertIfAbsent(UUID eventId, Instant processedAt);
}
