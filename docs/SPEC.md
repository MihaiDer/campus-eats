# CampusEats — Project Specification

"CampusEats" is a small canteen ordering app for a university Service Oriented Architecture project.
Business logic stays minimal and the code easy to read: the author knows Spring Boot and must explain
every part at the exam. Everything must run locally with `docker compose up --build`, with no cloud
account or paid service.

## User flow
1. A user registers, logs in, sees the menu and places an order.
2. The order is processed in the background: PENDING -> PREPARING -> READY.
3. The user sees status changes live, without refreshing.
4. When the order is READY, a serverless function generates a receipt.
5. A stats page shows total orders and the most popular items.

## Stack
- Java 25 (Temurin), current stable Spring Boot, Maven multi-module with the Maven Wrapper.
  Java 25 in the Docker images and the Lambda image too.
- React + TypeScript + Vite
- PostgreSQL, Redis, RabbitMQ, Kafka (KRaft), nginx, Docker Compose
- No Eureka, Config Server or Spring Cloud Gateway
- Development on Windows with PowerShell: commands must work there; shell scripts and mvnw keep LF
  line endings.

## Components
- **nginx**: single entry point, load balances 2 api-gateway replicas, supports WebSocket upgrade
- **api-gateway**: public Spring MVC web server; REST API, JWT validation, RestClient calls to internal
  services, STOMP WebSocket endpoint
- **auth-service**: register, login, BCrypt, JWT issuing
- **order-service**: seeded menu and orders; publishes jobs to RabbitMQ and events to Kafka
- **kitchen-service**: consumes RabbitMQ jobs, simulates preparation, reports status to order-service
- **analytics-service**: consumes Kafka events and stores statistics
- **receipt-function**: plain Java AWS Lambda handler, run locally in the official Lambda Java image
- **shell, orders-mfe, stats-mfe**: micro frontends using Vite Module Federation

## Rules
- RabbitMQ is only for work jobs. Kafka is only for order events: one topic `order-events`, keyed by
  orderId, with `eventType` `order.created` or `order.status-changed`.
- Publish messages only after the database transaction commits.
- Order status only moves forward (PENDING -> PREPARING -> READY); repeating the current or an
  earlier status is a successful no-op that publishes nothing.
- Each service that stores data has its own database, in one Postgres container.
- JWT on all routes except register, login and health. Users read only their own orders.
- Only nginx and the frontends are reachable from the host, apart from optional admin UIs.
  (Stages 1–2 publish the single api-gateway on port 8080 until nginx takes over in stage 3.)
- The gateway sets X-User-Id / X-Username only from the validated JWT, never from the client.
- Controller / service / repository layers, constructor injection, records for DTOs, no JPA entities
  in the API.
- Secrets in `.env`, with a committed `.env.example`.
- Healthchecks, connection retries, and modest memory limits for every container.
- Verify library APIs against the installed versions, not memory.
- Never claim something works unless it was run.

## Requirements to satisfy
Secured REST API with more than 2 internal microservices; load balancing and scalable WebSockets;
message broker; event streaming; FaaS; web app with server-side notifications; micro frontends;
containers; UML and C4 documentation.

## Repository
- Already a Git repository connected to GitHub (no `git init`).
- Folders: `backend/`, `frontend/`, `nginx/`, `docs/`. Micro frontends in `frontend/shell`,
  `frontend/orders-mfe` and `frontend/stats-mfe`.
- `.gitignore` excludes `.env`, `node_modules`, `dist`, `target` and IDE files. Never commit secrets.
- Commit after each stage with a clear message; do not push (the author pushes).

## Stages
1. auth, orders, gateway
2. RabbitMQ and kitchen
3. WebSockets, Redis, nginx
4. Kafka and analytics
5. FaaS
6. micro frontends
7. documentation and final test

After each stage: run it, fix errors, explain what was built and why, give commands to test it
manually (PowerShell), commit, then stop and wait.

Detailed design (ports, endpoints, tables, message formats): `docs/PLAN.md`.
