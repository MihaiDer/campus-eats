# UML sequence — placing an order

```mermaid
sequenceDiagram
    actor S as Student
    participant N as nginx
    participant G as api-gateway (1 of 2)
    participant O as order-service
    participant DB as order_db
    participant K as Kafka order-events
    participant R as RabbitMQ kitchen.orders
    participant KS as kitchen-service
    participant RD as Redis order-status
    participant F as receipt-function
    participant A as analytics-service

    S->>N: POST /api/orders (Bearer JWT)
    N->>G: round robin
    G->>G: validate JWT, set X-User-Id from token
    G->>O: POST /orders
    O->>DB: INSERT order PENDING (transaction)
    DB-->>O: commit
    O->>K: order.created (after commit, @Order 1)
    O->>R: kitchen job (after commit, @Order 2)
    O-->>G: 201 OrderResponse
    G-->>S: 201
    K-->>A: order.created → order_status, item_stats
    R-->>KS: job (manual ack)
    KS->>O: PUT /internal/orders/{id}/status PREPARING
    O->>DB: UPDATE status (forward only), commit
    O->>K: order.status-changed
    O->>RD: PUBLISH order-status
    RD-->>G: every replica → STOMP /user/queue/orders
    KS->>O: PUT status READY (after ~5 s)
    O->>DB: UPDATE status, commit
    O->>K: order.status-changed
    O->>RD: PUBLISH order-status
    O->>F: invoke (after commit, timeouts 2 s / 5 s)
    F-->>O: receipt JSON
    O->>DB: INSERT receipts (new transaction)
    S->>G: GET /api/orders/{id}/receipt
    G->>O: GET /orders/{id}/receipt (X-User-Id)
    O-->>G: stored receipt, or call F again if missing (503 if it fails)
```
