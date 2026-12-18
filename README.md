# CampusEats

Canteen ordering app for the Service Oriented Architecture course.
Specification: [docs/SPEC.md](docs/SPEC.md) · Design: [docs/PLAN.md](docs/PLAN.md) ·
Architecture (C4): [docs/architecture.md](docs/architecture.md) ·
Sequence diagram: [docs/uml/order-sequence.md](docs/uml/order-sequence.md) ·
Per-stage summaries and test commands: [docs/stages/](docs/stages/)

## Run (Windows PowerShell)

Requires Docker Desktop. Java 25 is needed only to run the tests on the host, Node 22+ only for
the WebSocket demo script.

```powershell
Copy-Item .env.example .env      # then replace every value in .env
docker compose up --build -d --wait
docker compose ps                # every service "healthy"
```

- API + WebSocket: http://localhost:8080 (`ws://localhost:8080/ws`), nginx → 2 api-gateway replicas
- RabbitMQ management UI: http://localhost:15672 (login from `.env`)
- Frontends (being built in `frontend/`): shell http://localhost:3000, orders-mfe :3001, stats-mfe :3002

Quick check:

```powershell
$api = 'http://localhost:8080'
Invoke-RestMethod -Method Post "$api/api/auth/register" -ContentType 'application/json' -Body '{"username":"ana","password":"secret123"}'
$login = Invoke-RestMethod -Method Post "$api/api/auth/login" -ContentType 'application/json' -Body '{"username":"ana","password":"secret123"}'
$h = @{ Authorization = "Bearer $($login.token)" }
Invoke-RestMethod "$api/api/menu" -Headers $h
Invoke-RestMethod -Method Post "$api/api/orders" -Headers $h -ContentType 'application/json' -Body '{"items":[{"menuItemId":1,"quantity":2}]}'
Invoke-RestMethod "$api/api/stats" -Headers $h | ConvertTo-Json -Depth 5
```

Live updates without a frontend: `cd scripts\ws-demo; npm install; node ws-demo.mjs`

## Tests

```powershell
cd backend
.\mvnw test                      # Testcontainers starts Postgres, RabbitMQ, Redis, Kafka (Docker must run)
```

## Requirements → where they are implemented

| Requirement | Implementation |
|---|---|
| Secured REST API, > 2 internal microservices | `backend/api-gateway` (`config/SecurityConfig.java`, JWT), `backend/auth-service`, `backend/order-service`, `backend/kitchen-service`, `backend/analytics-service` |
| Load balancing | `nginx/nginx.conf` (round robin), `docker-compose.yml` (`api-gateway` `replicas: 2`), `gateway/config/GatewayInstanceFilter.java` |
| Scalable WebSockets | `gateway/config/WebSocketConfig.java`, `StompSecurityInterceptor.java`, `messaging/OrderStatusRedisListener.java`; `order/messaging/OrderStatusRedisPublisher.java` (Redis fan-out) |
| Message broker (RabbitMQ) | `order/messaging/KitchenJobPublisher.java`, `order/config/RabbitConfig.java`, `kitchen/messaging/KitchenJobListener.java`, `kitchen/config/RabbitConfig.java` |
| Event streaming (Kafka) | `order/messaging/OrderEventKafkaPublisher.java`, `analytics/messaging/OrderEventListener.java`, `analytics/config/KafkaConfig.java` (retries + DLT), `analytics/service/OrderEventService.java` |
| FaaS | `backend/receipt-function` (`ReceiptHandler.java`, `Dockerfile` on `public.ecr.aws/lambda/java:25`); caller: `order/messaging/ReceiptListener.java`, `order/service/ReceiptIssuer.java`, `order/service/ReceiptService.java`, `order/client/ReceiptClient.java` |
| Server-side notifications | STOMP `/user/queue/orders` (WebSocket row above) |
| Micro frontends | `frontend/` (being built) |
| Containers | `docker-compose.yml`, `backend/Dockerfile`, `backend/postgres-init/01-create-databases.sh` |
| UML + C4 | `docs/architecture.md`, `docs/uml/order-sequence.md` |

## Status

- [x] Stage 1: auth-service, order-service, api-gateway, Postgres
- [x] Stage 2: RabbitMQ and kitchen-service
- [x] Stage 3: WebSockets, Redis, nginx
- [x] Stage 4: Kafka and analytics-service
- [x] Stage 5: receipt-function (FaaS)
- [x] Stage 6: micro frontends
- [x] Stage 7: documentation and final test
