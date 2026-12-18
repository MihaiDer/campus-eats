# CampusEats

Canteen ordering app for the Service Oriented Architecture course.
Specification: [docs/SPEC.md](docs/SPEC.md) · Design: [docs/PLAN.md](docs/PLAN.md)

## Run (Windows PowerShell)

Requires Docker Desktop. Java 25 is needed only to run the tests on the host.

```powershell
Copy-Item .env.example .env      # then replace every value in .env
docker compose up --build -d
docker compose ps                # wait until every service is "healthy"
```

The API is available at http://localhost:8080 and the RabbitMQ management UI at
http://localhost:15672 (login: `RABBITMQ_USER` / `RABBITMQ_PASSWORD` from `.env`).

## Tests

```powershell
cd backend
.\mvnw test                      # order/kitchen tests start Postgres and RabbitMQ with Testcontainers (Docker must run)
```

## Status

- [x] Stage 1: auth-service, order-service, api-gateway, Postgres
- [x] Stage 2: RabbitMQ and kitchen-service
- [ ] Stage 3: WebSockets, Redis, nginx
- [ ] Stage 4: Kafka and analytics-service
- [ ] Stage 5: receipt-function (FaaS)
- [ ] Stage 6: micro frontends
- [ ] Stage 7: documentation and final test
