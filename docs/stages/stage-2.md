# Stage 2 — RabbitMQ and kitchen-service

## What was built and why

| Part | What | Why |
|---|---|---|
| order-service `KitchenJobPublisher` | After an order is saved, sends `{orderId, items}` to exchange `kitchen`, routing key `order.prepare`, queue `kitchen.orders` | `@TransactionalEventListener(AFTER_COMMIT)`: the job is sent only if the order really exists in the database (no job after a rollback) |
| order-service `PUT /internal/orders/{id}/status` | Forward-only status: `PENDING -> PREPARING -> READY`; the same or an earlier status is a 200 no-op | A redelivered or repeated job cannot move an order backwards. The row is locked with `SELECT ... FOR UPDATE`, so two concurrent updates run one after the other. Not routed by the api-gateway, so not reachable from outside |
| kitchen-service `KitchenJobListener` | Manual ack, prefetch 1. Success → ack. Failure → copy with `x-attempt + 1` and 5 s expiration to `kitchen.orders.retry` (expired messages go back to `kitchen.orders`), then ack the original. Attempt 3 fails → reject to `kitchen.orders.dlq`. Unreadable JSON → straight to the DLQ | Failed jobs are retried with a delay but never loop forever; nothing is lost silently |
| kitchen-service `KitchenService` | `PREPARING`, wait 5 s, `READY` via RestClient (2 s connect / 5 s read timeouts) | Simulates cooking. Every step is safe to repeat because of the forward-only rule |
| RabbitMQ 4.4 container | Healthcheck, 512 MB limit, management UI only on `127.0.0.1:15672`, credentials from `.env` | Work queue broker; the UI is an optional admin tool |

### Fix made at the start of stage 3: ack only after RabbitMQ confirms the retry copy

The original listener did `rabbitTemplate.send(copy)` and then acked the original right away.
Without publisher confirms, `send` returns as soon as the bytes are written, so if RabbitMQ refused
the copy (e.g. the retry queue was full) or could not route it (missing binding), the job was gone.

Now (`KitchenJobListener.sendRetryCopyAndWaitForConfirm`):
- `spring.rabbitmq.publisher-confirm-type: correlated`: RabbitMQ answers ack/nack for each publish;
  the listener waits for it on a `CorrelationData` future (max 5 s, `app.kitchen.confirm-timeout`).
- `publisher-returns: true` + `template.mandatory: true`: a copy that reaches no queue is returned
  instead of dropped; `CorrelationData.getReturned()` is then set.
- Only after a positive confirm and no return is the original acked. Otherwise the original is
  rejected with `requeue=false`, so it lands in `kitchen.orders.dlq`: not lost, and it cannot loop.

New tests in `KitchenJobListenerTest` (real RabbitMQ via Testcontainers):
- `whenTheBrokerNacksTheRetryCopyTheOriginalIsDeadLetteredNotLost`: a policy
  (`max-length 0`, `overflow reject-publish`) makes RabbitMQ nack the copy.
- `whenTheRetryCopyIsUnroutableTheOriginalIsDeadLetteredNotLost`: the retry binding is removed,
  so the copy is returned as `NO_ROUTE`.

Both tests failed against the old listener (job lost, nothing in the DLQ) and pass now:

```
ERROR ... KitchenJobListener : Order 901: retry copy not confirmed (nacked by the broker: null); sending the job to kitchen.orders.dlq
ERROR ... KitchenJobListener : Order 902: retry copy not confirmed (unroutable: NO_ROUTE); sending the job to kitchen.orders.dlq
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in com.campuseats.kitchen.KitchenJobListenerTest
```

## Tests

```powershell
cd backend
.\mvnw -pl order-service,kitchen-service test     # Docker must run (Testcontainers)
```

- order-service: job sent after commit, no job after rollback, forward-only status (repeat, earlier,
  skip a step), 404 / 400 cases, users see only their own orders.
- kitchen-service: normal flow, duplicate job, 3 attempts then DLQ, unreadable job to DLQ, retry copy
  nacked or unroutable → original dead-lettered.
- api-gateway: `/internal/**` is not reachable through the gateway.

## Manual test (PowerShell)

Since stage 3 the API is reached through nginx, still at `http://localhost:8080`.

```powershell
docker compose up --build -d --wait

# log in (register first if needed) and place an order
Invoke-RestMethod -Method Post http://localhost:8080/api/auth/register -ContentType 'application/json' -Body '{"username":"ana","password":"secret123"}'
$login = Invoke-RestMethod -Method Post http://localhost:8080/api/auth/login -ContentType 'application/json' -Body '{"username":"ana","password":"secret123"}'
$h = @{ Authorization = "Bearer $($login.token)" }
$order = Invoke-RestMethod -Method Post http://localhost:8080/api/orders -Headers $h -ContentType 'application/json' -Body '{"items":[{"menuItemId":1,"quantity":2}]}'
$order.status                                         # PENDING

# watch the kitchen: PREPARING, then READY about 5 s later
Start-Sleep -Seconds 1; (Invoke-RestMethod http://localhost:8080/api/orders/$($order.id) -Headers $h).status   # PREPARING
Start-Sleep -Seconds 6; (Invoke-RestMethod http://localhost:8080/api/orders/$($order.id) -Headers $h).status   # READY
docker compose logs kitchen-service --since 1m

# forward-only: asking for an earlier status is a 200 no-op (internal endpoint, called from inside the network)
docker compose exec order-service curl -s -X PUT "http://localhost:8082/internal/orders/$($order.id)/status" -H "Content-Type: application/json" -d '{\"status\":\"PREPARING\"}'
# -> "status":"READY"

# /internal is not reachable through the public entry point
try { Invoke-RestMethod -Method Put "http://localhost:8080/internal/orders/$($order.id)/status" -Headers $h -ContentType 'application/json' -Body '{"status":"READY"}' } catch { $_.Exception.Response.StatusCode }

# retry and dead-letter queue: publish a job for an order that does not exist (order-service answers 404)
$cfg  = Get-Content .env | Where-Object { $_ -match '^\w+=' } | ConvertFrom-StringData
$cred = New-Object PSCredential($cfg.RABBITMQ_USER, (ConvertTo-SecureString $cfg.RABBITMQ_PASSWORD -AsPlainText -Force))
$job  = @{ properties = @{ content_type = 'application/json' }; routing_key = 'order.prepare'; payload = '{"orderId":999999,"items":[]}'; payload_encoding = 'string' } | ConvertTo-Json
Invoke-RestMethod -Method Post http://localhost:15672/api/exchanges/%2F/kitchen/publish -Credential $cred -ContentType 'application/json' -Body $job
Start-Sleep -Seconds 13
docker compose logs kitchen-service --since 20s --no-log-prefix 2>&1 | Select-String "999999"
docker compose exec rabbitmq rabbitmqctl -q list_queues name messages consumers   # kitchen.orders.dlq 1
docker compose exec rabbitmq rabbitmqctl -q purge_queue kitchen.orders.dlq        # clean up
```

Output of the dead-letter part (run on 2026-12-18):

```
KitchenJobListener : Order 999999: attempt 1/3 failed (404 Not Found: ...); retrying in PT5S
KitchenJobListener : Order 999999: attempt 2/3 failed (404 Not Found: ...); retrying in PT5S
KitchenJobListener : Order 999999: attempt 3/3 failed (404 Not Found: ...); sending the job to kitchen.orders.dlq

name                  messages  consumers
kitchen.orders.retry  0         0
kitchen.orders.dlq    1         0
kitchen.orders        0         1
```
