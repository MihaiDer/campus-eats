# Stage 3 — WebSockets, Redis Pub/Sub and nginx

## What was built and why

```
browser / ws-demo ──► nginx :8080 ──round robin──► api-gateway-1 ─┐  each replica: STOMP endpoint /ws,
                                                └► api-gateway-2 ─┤  in-memory broker for ITS sessions
                                                                  │  (subscribed to Redis "order-status")
kitchen ──PUT status──► order-service ──commit──► Redis PUBLISH "order-status" ──► every replica
```

| Part | What | Why |
|---|---|---|
| order-service `OrderService.updateStatus` | Raises `OrderStatusChangedEvent` only when the status really moves forward | No-op updates (redelivered jobs) publish nothing |
| order-service `OrderStatusRedisPublisher` | `@TransactionalEventListener(AFTER_COMMIT)` → `PUBLISH order-status {orderId, userId, status, changedAt}` | Only committed changes are announced. Every exception is caught and logged; Redis timeouts are 1 s; Redis health is excluded from `/actuator/health`. A Redis outage never breaks an order |
| api-gateway `RedisConfig` + `OrderStatusRedisListener` | Each replica subscribes to `order-status` (`RedisMessageListenerContainer`, re-subscribes after Redis restarts) | Redis Pub/Sub gives every subscriber every message, so every replica sees every status change |
| api-gateway `OrderNotificationService` | `convertAndSendToUser(userId, "/queue/orders", {orderId, status, changedAt})` | Delivers only to the sessions of that user on this replica. Other users, and replicas where the user is not connected, get nothing. That's why nginx needs no sticky sessions |
| api-gateway `WebSocketConfig` | STOMP over native WebSocket at `/ws`, simple broker `/queue`, user prefix `/user`, allowed origin `http://localhost:3000` only | Handshake from another origin → 403 |
| api-gateway `StompSecurityInterceptor` | Checks every client frame: `CONNECT` needs `Authorization: Bearer <jwt>` (same `JwtDecoder` as REST: signature, expiry, issuer); principal = `sub` = user id. `SUBSCRIBE` allowed only to `/user/queue/orders` after CONNECT. `SEND` always rejected | Any violation → STOMP `ERROR` frame and the connection is closed |
| api-gateway `SecurityConfig` | `GET /ws` is permitted at the HTTP level | Browsers cannot put an Authorization header on a WebSocket handshake; the JWT is checked on CONNECT instead |
| nginx (`nginx/nginx.conf`, `nginx:1.30-alpine`) | Host port 8080 → round robin over `api-gateway:8080`, re-resolved via Docker DNS every 10 s (`resolve`); `Upgrade`/`Connection` headers and a 1 h read timeout for `/ws`; failed connects retried on the other replica (1 s connect timeout) | Single entry point, scalable gateways |
| docker-compose | `redis:8.8-alpine` (password from `.env`, no persistence, 64 MB); `api-gateway` with `deploy.replicas: 2` and **no** `ports`; `nginx` publishes 8080 | Only nginx (and the optional RabbitMQ UI) is reachable from the host |
| `scripts/ws-demo` | Node script (`ws@8.23.3`): logs in two users, opens WebSocket connections, places an order and prints the live updates | Testing without a frontend |

New secret: `REDIS_PASSWORD` (added to `.env.example`; a random value was added to the local `.env`).

Measured memory (`docker stats`): gateways ~235–255 MB of 512 MB, order-service ~330 MB, nginx ~3 MB
of 32 MB, Redis ~5 MB of 64 MB.

### Problems found while running it, and fixes

- **WebSocket handshake returned 400 through nginx.** In nginx, a `location` that sets any
  `proxy_set_header` drops *all* headers inherited from the server block. `/ws` set only
  `Upgrade`/`Connection`, so `Host` became the upstream name `api_gateway`, and Tomcat rejects `_`
  in host names. Fix: all `proxy_set_header` lines live once at server level.
- **Stopping a replica: occasionally one request gets 504.** A stopped container's IP does not
  answer, so nginx waits for the connect timeout, marks the replica down and retries on the
  other one (the usual case; that request just takes ~1 s longer). In 2 of 5 trials a single request
  got 504 instead. The nginx log shows that in those cases the replica was not "temporarily
  disabled": the 10 s DNS refresh removed it from the peer list while that request was connecting,
  so it had nothing left to retry. The connect timeout was lowered from 2 s to 1 s to shrink this
  window. Remaining limitation (also in `docs/PLAN.md` section 7): at the moment a replica
  disappears, at most one in-flight request may fail; all later requests go to the remaining replica.

## Tests (all run, 43 in total, `BUILD SUCCESS`)

```powershell
cd backend
.\mvnw test        # Docker must run: Testcontainers starts Postgres, RabbitMQ and Redis
```

| Module | Tests | New in stage 3 |
|---|---|---|
| auth-service | 3 | – |
| order-service | 13 | `OrderStatusRedisTest`: one Redis message per real change (PREPARING, READY), none for no-ops or for placing an order, JSON = `{orderId, userId, status, changedAt}`. `RedisDownTest`: no Redis at all → status change still 200, saved, and fast |
| api-gateway | 21 | `WebSocketTest` (real server + real Redis, raw STOMP frames): other origin → 403; CONNECT without/forged token → ERROR + closed; valid token → CONNECTED; SUBSCRIBE to `/user/8/queue/orders`, `/queue/orders`, `/topic/orders` → ERROR; SEND → ERROR; a Redis message for user 7 reaches both of user 7's sessions with exactly `{orderId, status, changedAt}` and user 8 gets nothing; unreadable Redis message ignored |
| kitchen-service | 6 | the 2 publisher-confirm tests (see stage-2.md) |

## Proof with real output (2026-12-18, clean `docker compose up --build -d --wait`)

Replica ids: `5d053da77912` = `campus-eats-api-gateway-1`, `babd0c980791` = `campus-eats-api-gateway-2`.

**Only nginx is published; requests reach both replicas (`X-Gateway-Instance`):**

```
NAME                            STATUS                    PORTS
campus-eats-api-gateway-1       Up 21 seconds (healthy)
campus-eats-api-gateway-2       Up 21 seconds (healthy)
campus-eats-nginx-1             Up 10 seconds (healthy)   0.0.0.0:8080->80/tcp, [::]:8080->80/tcp
campus-eats-rabbitmq-1          Up 38 seconds (healthy)   127.0.0.1:15672->15672/tcp
campus-eats-redis-1             Up 38 seconds (healthy)   6379/tcp
...
--- 1. Load balancing: 6 requests through nginx
babd0c980791
5d053da77912
babd0c980791
5d053da77912
babd0c980791
5d053da77912
```

**The same user connected to both replicas gets every update on both connections; another user
gets nothing** (`node ws-demo.mjs`; demo-bob is even on the same replica as one of alice's connections):

```
12:44:38.694 [alice@babd0c980791] connected and subscribed to /user/queue/orders
12:44:38.769 [alice@5d053da77912] connected and subscribed to /user/queue/orders
12:44:38.782 [bob@babd0c980791] connected and subscribed to /user/queue/orders
12:44:39.516 alice placed order 9 (status PENDING, total 44) via gateway 5d053da77912
12:44:40.008 [alice@5d053da77912] order 9 -> PREPARING (changedAt 2026-12-18T12:44:39.626195Z)
12:44:40.016 [alice@babd0c980791] order 9 -> PREPARING (changedAt 2026-12-18T12:44:39.626195Z)
12:44:45.055 [alice@babd0c980791] order 9 -> READY (changedAt 2026-12-18T12:44:45.043758Z)
12:44:45.055 [alice@5d053da77912] order 9 -> READY (changedAt 2026-12-18T12:44:45.043758Z)

---------- summary ----------
PASS  alice@babd0c980791 received: PREPARING, READY
PASS  alice@5d053da77912 received: PREPARING, READY
PASS  bob@babd0c980791 received: nothing
replicas used by alice's connections: babd0c980791, 5d053da77912
```

**Another origin is refused:** `node ws-demo.mjs --origin http://evil.example` →
`ERROR: handshake refused: HTTP 403 (origin http://evil.example)`

**Still works after one replica is stopped** (`docker stop campus-eats-api-gateway-2`):

```
200 5d053da77912      (x6: all requests now go to the remaining replica)
...
12:45:06.111 alice placed order 10 (status PENDING, total 44) via gateway 5d053da77912
12:45:06.123 [alice@5d053da77912] order 10 -> PREPARING (changedAt 2026-12-18T12:45:06.113928Z)
12:45:11.141 [alice@5d053da77912] order 10 -> READY (changedAt 2026-12-18T12:45:11.131795Z)
PASS  alice@5d053da77912 received: PREPARING, READY
PASS  bob@5d053da77912 received: nothing
```

**Redis down does not break orders** (`docker compose stop redis`, then place an order):

```
placed order 11: PENDING
order 11 after 8 s: READY
OrderService               : Order 11 status PENDING -> PREPARING
OrderStatusRedisPublisher  : Redis: could not publish order 11 status PREPARING: org.springframework.dao.QueryTimeoutException: Redis command timed out
OrderService               : Order 11 status PREPARING -> READY
OrderStatusRedisPublisher  : Redis: could not publish order 11 status READY: ...QueryTimeoutException...
campus-eats-order-service-1 Up About a minute (healthy)
```

After `docker compose start redis` both replicas re-subscribed by themselves: the next `ws-demo` run
passed on both replicas again.

## Manual test (PowerShell)

```powershell
docker compose up --build -d --wait
docker compose ps                    # only nginx (8080) and rabbitmq UI (127.0.0.1:15672) have ports

# 1. Load balancing: the instance alternates between the two replicas
1..6 | ForEach-Object { (Invoke-WebRequest http://localhost:8080/actuator/health -UseBasicParsing).Headers['X-Gateway-Instance'] }
docker ps --filter name=api-gateway --format "{{.ID}}  {{.Names}}"     # container id -> replica name

# 2. Live updates: demo-alice on both replicas, demo-bob on one; exit code 0 = all PASS
cd scripts\ws-demo
npm install                          # once
node ws-demo.mjs; "exit code: $LASTEXITCODE"
node ws-demo.mjs --origin http://evil.example      # handshake refused: HTTP 403
cd ..\..

# 3. One replica stopped: REST and WebSocket keep working on the other one
docker stop campus-eats-api-gateway-2
Start-Sleep -Seconds 12              # nginx re-resolves the replicas every 10 s
1..6 | ForEach-Object { $r = Invoke-WebRequest http://localhost:8080/actuator/health -UseBasicParsing; "$($r.StatusCode) $($r.Headers['X-Gateway-Instance'])" }
cd scripts\ws-demo; node ws-demo.mjs; cd ..\..
docker start campus-eats-api-gateway-2

# 4. Redis down: orders still reach READY, order-service stays healthy
docker compose stop redis
$login = Invoke-RestMethod -Method Post http://localhost:8080/api/auth/login -ContentType 'application/json' -Body '{"username":"demo-alice","password":"secret123"}'
$h = @{ Authorization = "Bearer $($login.token)" }
$order = Invoke-RestMethod -Method Post http://localhost:8080/api/orders -Headers $h -ContentType 'application/json' -Body '{"items":[{"menuItemId":2,"quantity":1}]}'
Start-Sleep -Seconds 8
(Invoke-RestMethod http://localhost:8080/api/orders/$($order.id) -Headers $h).status    # READY
docker compose logs order-service --since 30s --no-log-prefix 2>&1 | Select-String "Redis:"
docker compose start redis
docker compose up -d --wait

# 5. Redis: both replicas are subscribed (prints "order-status" and 2); watch the channel live in a second window
docker compose exec redis redis-cli pubsub numsub order-status
docker compose exec redis redis-cli subscribe order-status
```

STOMP rules (no token, forged token, other destinations, SEND) are covered by `WebSocketTest`
(`.\mvnw -pl api-gateway test`).
