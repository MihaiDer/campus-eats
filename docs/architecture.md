# CampusEats — Architecture (C4)

Describes what exists in the code. The micro frontends (shell :3000, orders-mfe :3001,
stats-mfe :3002) are being built in `frontend/` and are shown as such.

## Level 1 — System context

```mermaid
C4Context
    title CampusEats — System context
    Person(student, "Student", "Orders food, follows status live, views stats")
    System(campuseats, "CampusEats", "Canteen ordering system, runs locally with Docker Compose")
    Rel(student, campuseats, "Uses", "Browser: HTTP + WebSocket on localhost:8080 / :3000")
```

## Level 2 — Containers

```mermaid
C4Container
    title CampusEats — Containers (docker-compose.yml)
    Person(student, "Student")
    System_Boundary(ce, "CampusEats") {
        Container(fe, "shell / orders-mfe / stats-mfe", "React + Vite Module Federation", "Being built in frontend/ (:3000, :3001, :3002)")
        Container(nginx, "nginx", "nginx 1.30", "Only API entry point :8080; round robin, WebSocket upgrade")
        Container(gw, "api-gateway x2", "Spring Boot MVC", "JWT check, REST to internal services, STOMP /ws")
        Container(auth, "auth-service", "Spring Boot", "Register, login, BCrypt, issues JWT")
        Container(order, "order-service", "Spring Boot", "Menu, orders, forward-only status, publishes after commit")
        Container(kitchen, "kitchen-service", "Spring Boot", "Consumes kitchen jobs, sets PREPARING then READY")
        Container(analytics, "analytics-service", "Spring Boot", "Consumes order events, serves /stats")
        Container(receipt, "receipt-function", "Java AWS Lambda handler in Lambda Java 25 image", "Builds a receipt for a READY order")
        ContainerDb(pg, "postgres", "PostgreSQL 18", "auth_db, order_db, analytics_db")
        ContainerQueue(rabbit, "rabbitmq", "RabbitMQ 4.4", "Exchange kitchen, queue kitchen.orders (+retry, DLQ)")
        ContainerQueue(kafka, "kafka", "Apache Kafka 4.4 KRaft", "Topic order-events (3 partitions) + order-events.DLT")
        ContainerQueue(redis, "redis", "Redis 8.8", "Pub/Sub channel order-status")
    }
    Rel(student, fe, "Uses", "HTTP")
    Rel(student, nginx, "API + WebSocket", "HTTP/WS :8080")
    Rel(nginx, gw, "Round robin", "HTTP")
    Rel(gw, auth, "register/login", "REST")
    Rel(gw, order, "menu/orders/receipt + X-User-Id", "REST")
    Rel(gw, analytics, "GET /stats", "REST")
    Rel(order, rabbit, "kitchen job", "AMQP")
    Rel(kitchen, rabbit, "consumes", "AMQP")
    Rel(kitchen, order, "PUT /internal/orders/{id}/status", "REST")
    Rel(order, kafka, "order.created / order.status-changed", "Kafka")
    Rel(analytics, kafka, "group analytics", "Kafka")
    Rel(order, redis, "PUBLISH order-status", "Redis")
    Rel(gw, redis, "SUBSCRIBE order-status", "Redis")
    Rel(order, receipt, "invoke when READY", "HTTP (Lambda RIE)")
    Rel(auth, pg, "auth_db", "JDBC")
    Rel(order, pg, "order_db", "JDBC")
    Rel(analytics, pg, "analytics_db", "JDBC")
```

## Level 3 — Components of order-service

```mermaid
C4Component
    title order-service — Components
    Container_Boundary(os, "order-service") {
        Component(ctrl, "MenuController / OrderController / InternalOrderController", "Spring MVC", "REST API, identity from X-User-Id")
        Component(svc, "OrderService / MenuService / ReceiptService", "Spring service", "Transactions, forward-only status, raises in-memory events")
        Component(repo, "Repositories", "Spring Data JPA", "orders, order_items, menu_items, receipts")
        Component(kjp, "KitchenJobPublisher", "@TransactionalEventListener AFTER_COMMIT", "RabbitMQ job")
        Component(kafkap, "OrderEventKafkaPublisher", "@TransactionalEventListener AFTER_COMMIT", "Kafka events, key orderId")
        Component(redisp, "OrderStatusRedisPublisher", "@TransactionalEventListener AFTER_COMMIT", "Redis order-status")
        Component(rcl, "ReceiptListener / ReceiptIssuer / ReceiptClient", "AFTER_COMMIT + REQUIRES_NEW + RestClient", "Calls receipt-function on READY, saves receipt")
    }
    ContainerDb(pg, "order_db", "PostgreSQL")
    ContainerQueue(rabbit, "rabbitmq")
    ContainerQueue(kafka, "kafka")
    ContainerQueue(redis, "redis")
    Container(fn, "receipt-function", "Lambda")
    Rel(ctrl, svc, "calls")
    Rel(svc, repo, "uses")
    Rel(repo, pg, "JDBC")
    Rel(svc, kjp, "OrderPlacedEvent")
    Rel(svc, kafkap, "OrderPlacedEvent / OrderStatusChangedEvent")
    Rel(svc, redisp, "OrderStatusChangedEvent")
    Rel(svc, rcl, "OrderStatusChangedEvent (READY)")
    Rel(kjp, rabbit, "AMQP")
    Rel(kafkap, kafka, "Kafka")
    Rel(redisp, redis, "PUBLISH")
    Rel(rcl, fn, "HTTP")
```
