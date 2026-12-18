# Stage 4 — Kafka (KRaft) and analytics-service

## What was built

| Part | What |
|---|---|
| docker-compose `kafka` | `apache/kafka:4.4.0` (matches the Kafka client 4.4.0 managed by Spring Boot 4.2.1), single node in KRaft mode, `KAFKA_HEAP_OPTS=-Xms256m -Xmx512m`, 768 MB limit, broker auto-create off, volume `kafka-data`, not published to the host |
| order-service `OrderEventKafkaPublisher` | `AFTER_COMMIT` listener → topic `order-events` (3 partitions), key = orderId, JSON with `eventType` `order.created` / `order.status-changed` (only real status changes). `max.block.ms=1000`, `delivery.timeout.ms=10000`, errors caught and logged: **if Kafka is down the order still succeeds, but the event is lost (no outbox)** |
| ordering fix | A live run showed `order.status-changed` landing before `order.created`: the kitchen job was sent first, and the kitchen reported PREPARING while the first Kafka `send()` was still waiting for metadata. Now `@Order(1)` Kafka, then `@Order(2)` kitchen job |
| analytics-service (port 8084, `analytics_db`) | `@KafkaListener` group `analytics`, 3 consumer threads, `ack-mode: record` (the offset is committed after the DB transaction commits). One transaction per event: `processed_events` (duplicates ignored), `order_status` (forward only), `item_stats` (upsert) |
| error handling | `DefaultErrorHandler`: an invalid event is tried 3 times (1 s apart), then sent to `order-events.DLT` (same partition, with exception headers) and its offset is committed, so later events are not blocked. Database unreachable → retried every 5 s, never dead-lettered |
| api-gateway | `GET /api/stats` (JWT) → analytics-service `GET /stats` |

No new secrets (Kafka is PLAINTEXT and reachable only on the Docker network); `.env.example` unchanged.

## Verified (actually run)

- `.\mvnw -pl order-service,analytics-service,api-gateway test`: 48 tests, all pass (order 18, analytics 7,
  gateway 23). They cover: event JSON/key/partition; no event for no-ops; Kafka event queued before the
  kitchen job (this test fails if the order is swapped); Kafka down → order + status change succeed
  in < 3 s; new order in stats; duplicate event changes nothing; status never moves backwards;
  non-JSON and unknown-eventType events reach the DLT while the next event on the same partition is
  processed; `/api/stats` 401 without token, forwarded with token.
- `docker compose up --build -d --wait`: all containers healthy; `order-events` and `order-events.DLT`
  have 3 partitions; group `analytics` has 3 consumers.
- Live: `/api/stats` without token → 401; order 16 placed → `totalOrders` 2 → 3, `Caesar Salad` 2 appeared.
- Live (after the ordering fix, cold producer): order 15 events at offsets 0, 1, 2 = created, PREPARING, READY.

## NOT verified live in Docker (only covered by the automated tests, or not at all)

- Duplicate event through the real stack (test only).
- Stopping analytics-service, placing orders, restarting it and catching up (**not tested at all**).
- Invalid event → DLT in the running stack (test only).
- Kafka stopped while placing an order in the running stack (`KafkaDownTest` only).
- Database-down retry rule (unit test of the classification only).
- Stage 2/3 regression in Docker (ws-demo, replica stop, Redis down) was not rerun; the stage 2/3
  automated tests in order-service and api-gateway pass. kitchen-service tests were not rerun (unchanged).
- Memory use of Kafka and analytics-service (`docker stats`) was not measured.

## Manual test (PowerShell)

```powershell
docker compose up --build -d --wait
$api = 'http://localhost:8080'
$login = Invoke-RestMethod -Method Post "$api/api/auth/login" -ContentType 'application/json' -Body '{"username":"demo-alice","password":"secret123"}'
$h = @{ Authorization = "Bearer $($login.token)" }
Invoke-RestMethod "$api/api/stats" -Headers $h | ConvertTo-Json -Depth 5
Invoke-RestMethod -Method Post "$api/api/orders" -Headers $h -ContentType 'application/json' -Body '{"items":[{"menuItemId":3,"quantity":2}]}'
Start-Sleep -Seconds 3
Invoke-RestMethod "$api/api/stats" -Headers $h | ConvertTo-Json -Depth 5

# Topics and consumer group
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --describe --topic order-events
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --group analytics

# Catch-up (not yet verified): stop analytics, place orders, start it again, compare /api/stats
docker compose stop analytics-service
# ... place orders ...
docker compose start analytics-service

# Dead-letter topic contents
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic order-events.DLT --from-beginning --timeout-ms 5000
```
