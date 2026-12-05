# Book Worm backend

Spring Boot 3.3 / Java 21 / Maven service implementing every operation of [`api/openapi.yaml`](../api/openapi.yaml)
(60 operations, 46 paths) on the PostgreSQL schema in [`db/migrations`](../db/migrations).

- Base URL: `http://localhost:8080/api/v1`
- Swagger UI: `http://localhost:8080/swagger-ui.html` - OpenAPI JSON: `http://localhost:8080/v3/api-docs` - health: `/actuator/health`
- Data access: Spring `NamedParameterJdbcTemplate` (plain SQL, no JPA). Search uses the generated `product.search_tsv` column.

## Prerequisites

| Tool | Version | Notes |
|---|---|---|
| JDK | 21 | macOS: `brew install openjdk@21`, then `export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home` (Homebrew's `maven` otherwise picks the newest JDK) |
| Maven | 3.9+ | `brew install maven` |
| PostgreSQL | 15+ (tested on 16) | database `bookworm`, user/password `bookworm` (see [`db/README.md`](../db/README.md)) |

Docker is **not** required. Without Docker use Homebrew PostgreSQL:

```bash
brew install postgresql@16 && brew services start postgresql@16
psql postgres -c "CREATE ROLE bookworm LOGIN PASSWORD 'bookworm' CREATEDB"
psql postgres -c "CREATE DATABASE bookworm OWNER bookworm"
psql postgres -c "CREATE DATABASE bookworm_test OWNER bookworm"   # integration tests only
```

With Docker, `docker run -d -p 5432:5432 -e POSTGRES_DB=bookworm -e POSTGRES_USER=bookworm -e POSTGRES_PASSWORD=bookworm postgres:16` works as in `db/README.md`.

## Run

```bash
cd backend
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home   # if needed
mvn spring-boot:run            # or: mvn package && java -jar target/bookworm-backend-1.0.0.jar
```

Flyway applies `../db/migrations` (V1 schema, V2 reference data, V3 demo data) on startup, so the app must be started
from `backend/` (or set `FLYWAY_LOCATIONS`). To get an admin user (none is seeded):

```bash
BOOKWORM_ADMIN_EMAIL=admin@bookworm.test BOOKWORM_ADMIN_PASSWORD='Admin@1234' mvn spring-boot:run
```

## Configuration (environment variables)

| Variable | Default | Purpose |
|---|---|---|
| `SERVER_PORT` | `8080` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/bookworm` | JDBC URL |
| `DB_USER` / `DB_PASSWORD` | `bookworm` / `bookworm` | DB credentials |
| `FLYWAY_ENABLED` | `true` | Run migrations on startup |
| `FLYWAY_LOCATIONS` | `filesystem:../db/migrations` | Migration folder (single source: `db/migrations`) |
| `JWT_SECRET` | dev-only value | HS384 signing key, **at least 32 bytes; override outside local dev** |
| `JWT_TTL_SECONDS` | `86400` | Token lifetime |
| `APP_TIMEZONE` | `Asia/Kolkata` | Time zone for "today" (order numbers, delivery dates) |
| `BOOKWORM_ADMIN_EMAIL` / `BOOKWORM_ADMIN_PASSWORD` | empty | Creates this ADMIN member at startup when both are set |
| `RETURNS_AUTO_APPROVE` | `true` | Return requests are approved on creation (no approval endpoint in the contract) |

## Test

```bash
mvn test       # unit tests (*Test): pricing, state machine, recommendation scoring, payment idempotency, mock gateway
mvn verify     # unit tests + integration tests (*IT) against local PostgreSQL
```

Integration tests (`@SpringBootTest` + MockMvc) use the `test` profile: database `bookworm_test`
(`TEST_DB_URL`, `TEST_DB_USER`, `TEST_DB_PASSWORD` override it). The database is **cleaned and re-migrated** from
`../db/migrations` once per test run - never point it at a database you care about. Covered: guest -> browse -> cart ->
coupon -> summary -> order -> decline -> pay -> replay -> shipment/stock/cart effects, demo login, Buy It Again, guest-forbidden
cases, wallet pay and cancel-with-refund, returns, admin refunds, role enforcement, reviews, wishlist, address edit, search.

## Authentication

1. `POST /auth/guest` (no body) or `POST /auth/login` / `POST /auth/register` returns `{accessToken, tokenType: "Bearer", expiresIn, member}`.
2. Send `Authorization: Bearer <accessToken>`.
3. `x-access` levels: `PUBLIC` (no token), `OPTIONAL_AUTH` (token optional; anonymous = GUEST for catalog entitlements), `SESSION` (guest or member; else 401 `UNAUTHORIZED`), `MEMBER` (guest gets 403 `GUEST_NOT_ALLOWED`), `ADMIN` (403 `ADMIN_REQUIRED`).
4. `POST /auth/logout` revokes the token: its `jti` goes on an **in-memory deny-list** until the token expires. Per instance and lost on restart (acceptable for the mock/demo; use a shared store for several instances).

Demo credentials: `demo@bookworm.test` / `Demo@1234` (also `reader1..5@bookworm.test`, same password). Coupon `FLAT100`.

## Business rules

- `tax = round((subtotal - discount) x store.tax_rate_pct / 100, 2)` (18 %), delivery is always `0`, discount is never more than the subtotal, `total = subtotal + tax - discount`. No gift points anywhere.
- Order numbers: `BW-<yyyymmdd>-<6-digit id>`. State machine (data-model 3.4): `PENDING_PAYMENT -> CONFIRMED|CANCELLED`, `CONFIRMED -> SHIPPED|CANCELLED`, `SHIPPED -> DELIVERED`, `DELIVERED -> RETURN_REQUESTED`, `RETURN_REQUESTED -> RETURNED|DELIVERED`.
- `POST /orders` snapshots prices and leaves the cart intact. A successful payment confirms the order, takes stock, increases `copies_sold`, counts the coupon use, creates the shipment (ETA from `shipment_rate` for the address state) and empties the cart. Cancel (PENDING_PAYMENT or CONFIRMED) refunds a paid order (wallet payments back to the wallet), restores stock and cancels the shipment.
- Returns: member only, order `DELIVERED`, inside the store `RETURN` policy window (7 days from delivery), eBooks/audiobooks excluded, per-item quantity <= ordered - already requested. A return shipment is scheduled immediately. An admin refund with `returnRequestId` (`POST /payments/{id}/refunds`) restocks the items, marks the request `REFUNDED` and the order `RETURNED` once every request is finished.
- `PUT /members/me/addresses/{id}` inserts a new row and soft-deletes the old one (the returned `id` differs).

## Mock payment gateway

`POST /orders/{orderId}/payments` with a mandatory `Idempotency-Key` header (8-64 chars). The amount is always the order total.

| Input | Result |
|---|---|
| Card number ending `0000` | declined: `201`, `status=FAILED`, `failureReason="Card declined by issuer"` |
| Card expiry before the current month | declined: "Card expired" |
| UPI id starting `fail@` | declined: "UPI payment declined" |
| Any other card / UPI id | `SUCCESS`, `gatewayRef=MOCK-XXXXXX`, order `CONFIRMED` |
| `WALLET` (members only; guests get 403) | debits the wallet, `422 INSUFFICIENT_WALLET_BALANCE` when short |
| Same key + same order/method/instrument | `200` with the original result (no second charge) |
| Same key, other order/method/instrument | `409 IDEMPOTENCY_KEY_REUSED` |
| Order not `PENDING_PAYMENT` | `409 ORDER_NOT_PAYABLE` |

A decline keeps the order `PENDING_PAYMENT`; pay again with a **new** key. Card number, CVV, expiry and UPI id only pass through memory to the gateway
(request `toString()` is redacted, no request-body logging); only a masked `instrumentHint` (`VISA ****1111`, `as***@okbank`) is stored and returned.
Refunds (`POST /payments/{id}/refunds`, ADMIN) can never exceed the payment amount (`409 REFUND_EXCEEDS_PAYMENT`); the amount defaults to the remaining refundable value.

## Errors

All errors use `{code, message, details[{field,message}], traceId}` (`traceId` is also returned as the `X-Trace-Id` header). Codes: 400 `VALIDATION_FAILED`; 401 `UNAUTHORIZED`, `INVALID_CREDENTIALS`;
403 `GUEST_NOT_ALLOWED`, `ADMIN_REQUIRED`; 404 `NOT_FOUND` (also for other members' resources); 409 `EMAIL_ALREADY_REGISTERED`, `ALREADY_REVIEWED`, `ORDER_NOT_PAYABLE`, `ORDER_NOT_CANCELLABLE`,
`ORDER_NOT_RETURNABLE`, `OUT_OF_STOCK`, `ITEM_UNAVAILABLE`, `IDEMPOTENCY_KEY_REUSED`, `REFUND_EXCEEDS_PAYMENT`, `PAYMENT_NOT_REFUNDABLE`, `INVALID_STATE_TRANSITION`;
422 `COUPON_INVALID`, `CART_EMPTY`, `INSUFFICIENT_WALLET_BALANCE`, `RETURN_WINDOW_EXPIRED`, `RETURN_QUANTITY_EXCEEDED`, `ITEM_NOT_RETURNABLE`.

## Layout

```
src/main/java/com/bookworm/
  common/    error model, global exception handler, paging, money, trace id
  config/    typed settings, path prefix (/api/v1), OpenAPI info
  security/  JWT, deny-list, request filter, filter chain (only /api/v1/admin/** is guarded here)
  member/ store/ catalog/ order/ payment/ shipping/   controller | service | repository | dto
```

Access rules other than `/admin/**` are enforced in the services (`CurrentUser.session()` / `member()`), so 401/403 always use the Error model.
