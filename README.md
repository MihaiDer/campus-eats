# CampusEats

Canteen ordering app for the Service Oriented Architecture course.
Specification: [docs/SPEC.md](docs/SPEC.md) · Design: [docs/PLAN.md](docs/PLAN.md) ·
Per-stage summaries and test commands: [docs/stages/](docs/stages/)

## Run (Windows PowerShell)

Requires Docker Desktop. Java 25 is needed only to run the tests on the host, Node 22+ only for
the WebSocket demo script.

```powershell
Copy-Item .env.example .env      # then replace every value in .env
docker compose up --build -d --wait
docker compose ps                # every service "healthy"
```

The API and the WebSocket endpoint are available through nginx at http://localhost:8080
(`ws://localhost:8080/ws`), load balanced over 2 api-gateway replicas. The RabbitMQ management UI
is at http://localhost:15672 (login: `RABBITMQ_USER` / `RABBITMQ_PASSWORD` from `.env`).

## Live updates without a frontend

```powershell
cd scripts\ws-demo
npm install                      # once
node ws-demo.mjs                 # logs in, connects over WebSocket, places an order, prints the updates
```

## Tests

```powershell
cd backend
.\mvnw test                      # tests start Postgres, RabbitMQ and Redis with Testcontainers (Docker must run)
```

## Status

- [x] Stage 1: auth-service, order-service, api-gateway, Postgres
- [x] Stage 2: RabbitMQ and kitchen-service
- [x] Stage 3: WebSockets, Redis, nginx
- [ ] Stage 4: Kafka and analytics-service
- [ ] Stage 5: receipt-function (FaaS)
- [ ] Stage 6: micro frontends
- [ ] Stage 7: documentation and final test
