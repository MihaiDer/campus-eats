# Stage 5 — receipt-function (FaaS), minimum version

## What was built
- `backend/receipt-function`: plain Java Lambda handler `com.campuseats.receipt.ReceiptHandler::handleRequest`
  (no dependencies; the Lambda runtime maps JSON ↔ `Map`). Image `public.ecr.aws/lambda/java:25`
  (pulled, Java 25.0.5) with the Runtime Interface Emulator; compose service `receipt-function`,
  256 MB, healthcheck = an invoke, not published.
- order-service: table `receipts` (V3, `order_id` primary key → one receipt per order);
  `ReceiptListener` (AFTER_COMMIT on READY) → `ReceiptIssuer.issue` (REQUIRES_NEW, calls the function,
  saves); `GET /orders/{id}/receipt` via `ReceiptService`: other user's order or not READY → 404,
  stored → 200, missing → call again → 200 or 503. RestClient timeouts connect 2 s / read 5 s.
- api-gateway: `GET /api/orders/{id}/receipt` (JWT, user id from the token).

## Verified (run)
- `ReceiptTest` (fake function whose first call fails): order still READY without a receipt; other user
  404 without calling the function; owner GET retries → 200, saved; second GET uses the stored receipt.
- Function image invoked directly with curl → `CE-2026-000042` receipt JSON.
- Live through nginx: order 18 → READY → `Receipt saved for order 18` in the log; owner gets
  `CE-2026-000018`; demo-bob gets 404.

## Not verified
- Full `.\mvnw test` of all modules after stage 5 (only `ReceiptTest` and compile of the changed modules).
- receipt-function stopped in the live stack (only covered by the test); 503 path not tested.
- Concurrent receipt calls (primary-key race) not tested.
- The function call runs inside the REQUIRES_NEW transaction, holding a DB connection up to 5 s.
- The gateway read timeout (5 s) equals the function read timeout, so a very slow function can give
  503 from the gateway instead of order-service.

## Manual test (PowerShell)
```powershell
docker compose up --build -d --wait receipt-function order-service api-gateway
$api = 'http://localhost:8080'
$login = Invoke-RestMethod -Method Post "$api/api/auth/login" -ContentType 'application/json' -Body '{"username":"demo-alice","password":"secret123"}'
$h = @{ Authorization = "Bearer $($login.token)" }
$order = Invoke-RestMethod -Method Post "$api/api/orders" -Headers $h -ContentType 'application/json' -Body '{"items":[{"menuItemId":1,"quantity":2}]}'
Start-Sleep -Seconds 9
Invoke-RestMethod "$api/api/orders/$($order.id)/receipt" -Headers $h | ConvertTo-Json -Depth 5
```
