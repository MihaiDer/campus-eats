# CampusEats — working rules

Full specification: `docs/SPEC.md`. Read it before starting a stage.

- Work one stage at a time. After a stage: run it, fix errors, explain what and why, give PowerShell
  test commands, commit (never push), then stop and wait for approval.
- Keep business logic minimal and code easy to explain: controller / service / repository layers,
  constructor injection, records for DTOs, never expose JPA entities in the API.
- Java 25, current stable Spring Boot, Maven multi-module via the wrapper (`backend/mvnw`).
  No Eureka, Config Server or Spring Cloud Gateway.
- Verify library APIs and image tags against the installed versions, not memory.
- Never claim something works unless it was actually run.
- RabbitMQ = work jobs only. Kafka = one topic `order-events` (keyed by orderId, `eventType` field).
  Publish only after the DB transaction commits. Order status only moves forward.
- One database per data-owning service, all in one Postgres container.
- JWT everywhere except register, login, health. Users read only their own orders.
- Only nginx and the frontends are published to the host (admin UIs optional).
- Secrets live in `.env` (git-ignored); keep `.env.example` in sync.
- Every container: healthcheck, connection retries, modest memory limit.
- The user is on Windows/PowerShell: give PowerShell commands; keep LF endings for `*.sh` and `mvnw`.
