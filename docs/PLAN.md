# CampusEats — Implementation Plan

Companion to `docs/SPEC.md`. Versions checked on 2026-12-18: Temurin 25.0.5, Spring Boot 4.2.1
(latest on Maven Central), Docker 29.9, Docker Compose v5.7. Docker Desktop has ~7.4 GB of memory.

## 1. Folder structure

```
campus-eats/
├── docker-compose.yml
├── .env.example            (committed; .env is git-ignored)
├── .gitattributes          (LF for *.sh and mvnw)
├── CLAUDE.md
├── README.md
├── backend/
│   ├── pom.xml             (parent: Spring Boot 4.2.1, Java 25, lists the modules)
│   ├── Dockerfile          (one shared multi-stage Dockerfile for all Spring services, ARG SERVICE)
│   ├── .dockerignore
│   ├── mvnw, mvnw.cmd, .mvn/wrapper/
│   ├── postgres-init/
│   │   └── 01-create-databases.sh   (one database + one user per service, passwords from .env)
│   ├── api-gateway/        pom.xml, src/main/java/com/campuseats/gateway/...
│   ├── auth-service/       pom.xml, src/main/java/com/campuseats/auth/...
│   │                       src/main/resources/db/migration/ (Flyway)
│   ├── order-service/      pom.xml, src/main/java/com/campuseats/order/...
│   │                       src/main/resources/db/migration/ (Flyway)
│   ├── kitchen-service/    pom.xml, src/main/java/com/campuseats/kitchen/...
│   ├── analytics-service/  pom.xml, src/main/java/com/campuseats/analytics/...
│   │                       src/main/resources/db/migration/ (Flyway)
│   └── receipt-function/   pom.xml, Dockerfile, src/main/java/com/campuseats/receipt/...
│                           (plain Java Lambda handler, no Spring)
├── frontend/
│   ├── shell/              (host: login/register, layout, routing, holds the JWT)
│   ├── orders-mfe/         (remote: menu, place order, my orders with live status, receipt)
│   └── stats-mfe/          (remote: statistics page)
│                           each: package.json, vite.config.ts, src/, Dockerfile, nginx.conf
├── nginx/
│   └── nginx.conf          (upstream with 2 api-gateway replicas, WebSocket upgrade)
└── docs/
    ├── SPEC.md
    ├── PLAN.md
    ├── architecture.md     (C4: context, container, component — Mermaid)
    └── uml/                (sequence + class diagrams — Mermaid)
```

Inside every Spring service: `controller/`, `service/`, `repository/`, `entity/`, `dto/` (records),
`config/`, `exception/`, and `messaging/` for broker publishers and listeners (the messaging
equivalent of `controller/`). Constructor injection only; JPA entities never leave the service layer.

Docker images: multi-stage build (Temurin 25 JDK + Maven wrapper → Temurin 25 JRE). The build
context is `backend/` so the parent POM is available. The receipt function uses the official AWS
Lambda Java 25 base image (tag verified in stage 5). Frontends are built in Docker with the current
Node LTS image (tag verified in stage 6) and served by nginx.

## 2. Ports

| Container | Internal port | Host port |
|---|---|---|
| nginx (API + WebSocket entry point, from stage 3) | 80 | **8080** |
| shell | 80 | **3000** |
| orders-mfe | 80 | **3001** |
| stats-mfe | 80 | **3002** |
| api-gateway | 8080 | stages 1–2: **8080** (1 replica); from stage 3: none (2 replicas behind nginx) |
| auth-service | 8081 | – |
| order-service | 8082 | – |
| kitchen-service | 8083 | – |
| analytics-service | 8084 | – |
| receipt-function (Lambda Runtime Interface Emulator) | 8080 | – |
| postgres | 5432 | – |
| redis | 6379 | – |
| rabbitmq | 5672 | – |
| rabbitmq management UI (optional admin) | 15672 | 15672 |
| kafka (KRaft, single node) | 9092 | – |

The browser loads the shell from `http://localhost:3000` and calls the API at
`http://localhost:8080`, so the gateway allows CORS for origin `http://localhost:3000` only.
orders-mfe and stats-mfe send `Access-Control-Allow-Origin: http://localhost:3000` so the shell can
load their remote files.

**Load-balancing proof:** every gateway response carries `X-Gateway-Instance: <container hostname>`.

### Memory limits (to be adjusted after measuring with `docker stats`)

| Container | Limit | JVM / heap setting |
|---|---|---|
| each Spring service | 512 MB | `-XX:MaxRAMPercentage=50` |
| kafka | 768 MB | `KAFKA_HEAP_OPTS=-Xms256m -Xmx512m` |
| rabbitmq | 512 MB | – |
| postgres | 256 MB | – |
| redis | 64 MB | – |
| receipt-function | 256 MB | – |
| nginx, each frontend | 32 MB | – |

## 3. REST endpoints

### 3.1 Public API (nginx → api-gateway)

| Method | Path | Auth | Request → Response |
|---|---|---|---|
| POST | `/api/auth/register` | – | `{username, password}` → `201 {id, username}` |
| POST | `/api/auth/login` | – | `{username, password}` → `200 {token, username}` |
| GET | `/actuator/health` | – | `{status}` |
| GET | `/api/menu` | JWT | `[{id, name, price}]` |
| POST | `/api/orders` | JWT | `{items: [{menuItemId, quantity}]}` → `201 OrderResponse` |
| GET | `/api/orders` | JWT | `[OrderResponse]` — only the caller's orders |
| GET | `/api/orders/{id}` | JWT | `OrderResponse` — 404 if it belongs to another user |
| GET | `/api/orders/{id}/receipt` | JWT | `ReceiptResponse` — see section 5.5 |
| GET | `/api/stats` | JWT | `StatsResponse` |
| WS | `/ws` | JWT in STOMP CONNECT | see section 5.4 |

DTOs:
```
OrderResponse   = {id, status, total, createdAt, items: [{name, quantity, unitPrice}]}
ReceiptResponse = {receiptNumber, orderId, issuedAt, lines: [{name, quantity, unitPrice, lineTotal}],
                   total, text}
StatsResponse   = {totalOrders, ordersByStatus: {PENDING, PREPARING, READY},
                   popularItems: [{name, quantity}]}   (top 5)
ErrorResponse   = {status, error, message, timestamp}
```

JWT: HS256, secret `JWT_SECRET` from `.env` (at least 32 bytes), claims `sub` = user id,
`username`, `iss` = `campuseats-auth`, `exp` (1 h). Issued by auth-service, validated by api-gateway.

### 3.2 Identity propagation

The gateway **never forwards client-supplied headers**. It builds each downstream request itself
and sets `X-User-Id` and `X-Username` only from the validated JWT, so a client sending its own
`X-User-Id` cannot impersonate another user. Internal services trust these headers because they
are reachable only on the Docker network.

### 3.3 Internal endpoints (Docker network only)

| Service | Method | Path | Notes |
|---|---|---|---|
| auth-service | POST | `/auth/register` | BCrypt hash, 409 if username taken |
| auth-service | POST | `/auth/login` | 401 on bad credentials |
| order-service | GET | `/menu` | available items |
| order-service | POST | `/orders` | uses `X-User-Id`, `X-Username` |
| order-service | GET | `/orders` | filtered by `X-User-Id` |
| order-service | GET | `/orders/{id}` | filtered by `X-User-Id` |
| order-service | GET | `/orders/{id}/receipt` | filtered by `X-User-Id` |
| order-service | PUT | `/internal/orders/{id}/status` | `{status}`; called by kitchen-service; forward-only (4.4) |
| analytics-service | GET | `/stats` | |
| receipt-function | POST | `/2015-03-31/functions/function/invocations` | Lambda RIE invoke URL |
| all Spring services | GET | `/actuator/health` | Docker healthchecks |

## 4. Database tables

One Postgres container. `postgres-init/01-create-databases.sh` creates one database and one owner
user per service (passwords from `.env`). Tables are created by Flyway migrations inside each
service; Hibernate only validates (`ddl-auto=validate`).

### 4.1 auth_db (auth-service)
```
users
  id             bigserial     PRIMARY KEY
  username       varchar(50)   NOT NULL UNIQUE
  password_hash  varchar(100)  NOT NULL
  created_at     timestamptz   NOT NULL
```

### 4.2 order_db (order-service)
```
menu_items
  id         bigserial     PRIMARY KEY
  name       varchar(100)  NOT NULL
  price      numeric(8,2)  NOT NULL
  available  boolean       NOT NULL DEFAULT true
  -- seeded with 8 items

orders
  id          bigserial      PRIMARY KEY
  user_id     bigint         NOT NULL
  username    varchar(50)    NOT NULL
  status      varchar(20)    NOT NULL   -- PENDING | PREPARING | READY
  total       numeric(10,2)  NOT NULL
  created_at  timestamptz    NOT NULL
  updated_at  timestamptz    NOT NULL
  INDEX (user_id)

order_items
  id            bigserial     PRIMARY KEY
  order_id      bigint        NOT NULL REFERENCES orders(id)
  menu_item_id  bigint        NOT NULL REFERENCES menu_items(id)
  item_name     varchar(100)  NOT NULL   -- copied so history survives menu changes
  unit_price    numeric(8,2)  NOT NULL
  quantity      int           NOT NULL CHECK (quantity > 0)

receipts                                   -- added in stage 5
  order_id        bigint       PRIMARY KEY REFERENCES orders(id)   -- at most one receipt per order
  receipt_number  varchar(30)  NOT NULL UNIQUE
  content         text         NOT NULL   -- JSON returned by the function
  created_at      timestamptz  NOT NULL
```

### 4.3 analytics_db (analytics-service)
```
processed_events
  event_id      uuid         PRIMARY KEY   -- duplicate Kafka deliveries are ignored
  processed_at  timestamptz  NOT NULL

order_status
  order_id    bigint       PRIMARY KEY
  status      varchar(20)  NOT NULL      -- only ever moves forward
  updated_at  timestamptz  NOT NULL

item_stats
  item_name      varchar(100)  PRIMARY KEY
  quantity_sold  bigint        NOT NULL
```

`totalOrders` = rows in `order_status`; `ordersByStatus` = group by `status`;
`popularItems` = top 5 of `item_stats`. kitchen-service has no database.

### 4.4 Order status rule

Status only moves forward: `PENDING -> PREPARING -> READY`. In order-service, a request to set the
current status or an earlier one is a **successful no-op**: it returns 200 with the unchanged order
and publishes nothing (no Kafka event, no Redis message, no receipt). Skipping a step
(`PENDING -> READY`) is allowed because it is still forward. This makes RabbitMQ redelivery safe:
if the kitchen processes the same job twice, the second run changes nothing.

## 5. Message formats (all JSON)

Every message is published only **after the database transaction commits**
(`@TransactionalEventListener(phase = AFTER_COMMIT)`).

### 5.1 RabbitMQ — work jobs only

| Item | Value |
|---|---|
| Exchange | `kitchen` (direct, durable) |
| Routing key | `order.prepare` |
| Queue | `kitchen.orders` (durable, dead-letter exchange `kitchen.dlx`) |
| Retry queue | `kitchen.orders.retry` (routing key `order.retry`, no consumer; expired messages go back to `kitchen.orders`) |
| Dead-letter queue | `kitchen.orders.dlq` on exchange `kitchen.dlx` (after 3 failed attempts) |
| Producer | order-service, after the order transaction commits |
| Consumer | kitchen-service, manual ack, prefetch 1 |

Both services declare `kitchen` and `kitchen.orders` with identical arguments, so the queue exists
whichever starts first; kitchen-service declares the retry and dead-letter parts.

**Retry rule (kitchen-service `KitchenJobListener`):** success → `ack`. Failure with attempts left →
send a copy with header `x-attempt` + 1 and a 5 s message expiration to `kitchen.orders.retry`,
wait for RabbitMQ's publisher confirm, then `ack` the original. If the copy is nacked, returned as
unroutable (`mandatory`) or not confirmed within 5 s, the original is not acked but
`reject(requeue=false)`ed to the DLQ, so the job is never lost. Failure on attempt 3 →
`reject(requeue=false)`, so RabbitMQ dead-letters
it to `kitchen.orders.dlq`. An unreadable (non-JSON) job is rejected straight to the DLQ.
A job is never requeued directly, so it cannot loop forever.

```json
{
  "orderId": 42,
  "items": [ { "name": "Pizza Margherita", "quantity": 2 } ]
}
```

Kitchen flow: `PUT /internal/orders/42/status {"status":"PREPARING"}` → wait ~5 s →
`PUT /internal/orders/42/status {"status":"READY"}`.

**Dead-letter behaviour:** an order whose job ends up in `kitchen.orders.dlq` keeps its last
status (PENDING or PREPARING). Nothing rolls it back or retries it automatically; an admin can
move the message back to `kitchen.orders` from the RabbitMQ management UI, and the forward-only
rule makes that safe.

### 5.2 Kafka — events only (KRaft, single broker)

| Item | Value |
|---|---|
| Topic | `order-events` (one topic for all order events) |
| Key | `orderId` |
| Producer | order-service |
| Consumer | analytics-service (consumer group `analytics`) |

Kafka guarantees ordering only **within one partition of one topic**. Using a single topic keyed
by `orderId` puts every event of an order in the same partition, so `order.created` always
arrives before that order's `order.status-changed` events.

`eventType = "order.created"`
```json
{
  "eventId": "6f1c2b9e-...",
  "eventType": "order.created",
  "orderId": 42,
  "userId": 7,
  "status": "PENDING",
  "items": [ { "menuItemId": 3, "name": "Pizza Margherita", "quantity": 2, "unitPrice": 18.50 } ],
  "total": 37.00,
  "occurredAt": "2026-12-18T12:00:00Z"
}
```

`eventType = "order.status-changed"`
```json
{
  "eventId": "a93d0c41-...",
  "eventType": "order.status-changed",
  "orderId": 42,
  "userId": 7,
  "oldStatus": "PENDING",
  "status": "PREPARING",
  "occurredAt": "2026-12-18T12:00:02Z"
}
```

Analytics rules (in one DB transaction per event):
1. If `eventId` is already in `processed_events`, ignore the event (duplicate delivery).
2. `order.created`: insert `order_status` and add the item quantities to `item_stats`.
3. `order.status-changed`: update `order_status` only if the new status is **later** than the
   stored one; never move it backwards.
4. Insert `eventId` into `processed_events`.

### 5.3 Redis pub/sub — WebSocket fan-out

| Item | Value |
|---|---|
| Channel | `order-status` |
| Publisher | order-service, after each status change commits |
| Subscribers | every api-gateway replica |

```json
{ "orderId": 42, "userId": 7, "status": "READY", "changedAt": "2026-12-18T12:00:07Z" }
```

Each replica receives every message and forwards it only to the STOMP sessions of that `userId`
it holds. This is why nginx can use plain round-robin without sticky sessions.

### 5.4 WebSocket (STOMP over native WebSocket, no SockJS)

| Step | Rule |
|---|---|
| Origin | only `http://localhost:3000` is allowed |
| Connect | `ws://localhost:8080/ws`, STOMP `CONNECT` with header `Authorization: Bearer <jwt>`; rejected without a valid JWT |
| Auth | gateway `ChannelInterceptor` validates the JWT and sets the user principal (= userId) |
| Subscribe | only `/user/queue/orders` is allowed; any other destination is rejected |
| Send | every client `SEND` frame is rejected (server → client only) |
| Server push | `MESSAGE` on `/user/queue/orders` |

Server push payload:
```json
{ "orderId": 42, "status": "PREPARING", "changedAt": "2026-12-18T12:00:02Z" }
```

Notifications are not stored. The frontend **reloads the order list after every connect and
reconnect**, so a notification missed while disconnected does not matter.

nginx forwards `Upgrade` and `Connection` headers for `/ws` and uses a long read timeout.

### 5.5 receipt-function (FaaS)

**Trigger:** when the READY status commits, an `AFTER_COMMIT` listener in order-service calls the
function over HTTP with short timeouts (connect 2 s, read 5 s) and saves the result in a **new
transaction** (`Propagation.REQUIRES_NEW`), because the original transaction has already
committed.

**Failure:** if the function is down or slow, the order stays READY and no receipt is saved.
`GET /api/orders/{id}/receipt` then works like this:
- order not READY → 404 "Receipt not ready";
- READY and receipt exists → 200 with the stored receipt;
- READY and no receipt → call the function now, save, return 200; if it fails again → 503.

**No duplicates:** `receipts.order_id` is the primary key and the receipt number is derived from
the order id. If two calls race, the second insert fails on the key and the existing receipt is
returned.

Request:
```json
{
  "orderId": 42,
  "username": "ana",
  "items": [ { "name": "Pizza Margherita", "quantity": 2, "unitPrice": 18.50 } ],
  "total": 37.00,
  "readyAt": "2026-12-18T12:00:07Z"
}
```

Response:
```json
{
  "receiptNumber": "CE-2026-000042",
  "orderId": 42,
  "issuedAt": "2026-12-18T12:00:07Z",
  "lines": [ { "name": "Pizza Margherita", "quantity": 2, "unitPrice": 18.50, "lineTotal": 37.00 } ],
  "total": 37.00,
  "text": "CampusEats receipt CE-2026-000042 ..."
}
```

## 6. End-to-end flow

1. Browser → nginx → gateway `POST /api/orders` → order-service saves the order as PENDING.
2. After commit: RabbitMQ job to `kitchen.orders`, Kafka `order.created` on `order-events`.
3. kitchen-service sets PREPARING, then READY, through the internal REST endpoint.
4. After each real status change commits: Kafka `order.status-changed` and Redis `order-status`.
5. Every gateway replica receives the Redis message and pushes it to the user's WebSocket.
6. On READY, order-service calls receipt-function and stores the receipt (new transaction).
7. analytics-service consumes `order-events`, ignoring duplicates, and updates its tables.

## 7. Design decisions and known limitations

- **Publish after commit** is simple to explain, but a message is lost if the broker is down at
  that exact moment. A transactional outbox would fix it; it is left out on purpose.
- **Dead-lettered jobs** leave the order in its last status until an admin re-queues them.
- **Missed WebSocket notifications** are not replayed; the frontend reloads on (re)connect.
- **Redis** is used only for WebSocket pub/sub fan-out. If it is down, status changes are still
  saved (the publish fails after a 1 s timeout and is logged); only the live push is lost.
- **Stopping a gateway replica**: nginx skips it after a 1 s connect timeout. If nginx's DNS
  refresh (every 10 s) removes the replica during exactly that second, that one request gets 504
  instead of being retried. WebSockets on the stopped replica close; the frontend reconnects.
- **Retries**: `depends_on` with `condition: service_healthy`, `restart: on-failure`, and the
  Spring Boot connection retries of RabbitMQ and Kafka clients.

## 8. Stages

1. auth-service, order-service (menu + orders), api-gateway with JWT; Postgres.
   Gateway published on host port 8080 (1 replica).
2. RabbitMQ and kitchen-service, forward-only status endpoint.
3. WebSockets in the gateway, Redis fan-out, nginx on port 8080 with 2 unpublished gateway replicas.
4. Kafka (KRaft, topic `order-events`) and analytics-service.
5. receipt-function in the Lambda Java image, `receipts` table.
6. micro frontends: shell, orders-mfe, stats-mfe (Node LTS build image, CORS for remotes).
7. C4 + UML documentation and a full end-to-end test.
