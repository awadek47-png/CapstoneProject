# Online Book Store iOS App – Plan

## Top-Level Overview

**Goal:** Deliver an online book store as an iOS app (SwiftUI) backed by REST services and PostgreSQL, following the supplied architecture diagram. Work is AI-augmented: IBM Bob for UI vibe coding and backend services, an ICA agent for test case generation.

**Architecture (from the diagram):**
- Entry flow: Registered User → User Login → Home Page; Guest User → Home Page → Browse → Add to Cart → Payment Processing → Shipment.
- Six business domains (backend modules):
  - **Member** – guest/registered users, login/logout, role & entitlement.
  - **Store** – create stores, catalogs, store policies.
  - **Catalog** – browse by entitlement, browse by category & brand, recommendations from order history, up-sell and cross-sell.
  - **Order** – create/modify order, checkout, confirm/cancel/return, order history, coupons (gift points are out of scope, see decisions).
  - **Payment** – gateway processing, refund, payment confirmation, gift & wallet.
  - **Shipping** – rate calculation, approximate delivery time, return shipment.

**Assumptions (made because the workspace is empty and no preference was given; change before implementing if wrong):**
- Backend: Java 21 + Spring Boot 3 (REST), Flyway migrations, springdoc/OpenAPI. Spec-first: the OpenAPI file is the contract for both the iOS client and the backend.
- Auth: JWT (access token); guests get a limited guest session/token.
- Payment gateway and shipping carrier are **mocked** behind interfaces (no real provider named).
- "Books" are the product type; Brand = Publisher, Category = Genre.
- Deployment: Docker Compose locally (Postgres + backend). OpenShift (ROSA/ROKS) manifests are optional and only done if cluster access exists.
- The data model is derived manually from the architecture diagram, the feature description and the five web UI designs below.

**Feature description provided by the user (source of truth for screens and stories):**
- **Landing page:** shows available books; select books; buy and commit a payment.
- **Catalogue page:** select product category; access catalogue per category; browse brands; select a product; related products shown for selection; user browses order history with a **Buy It Again** feature.
- **Shopping cart:** add product(s) to basket; recommend items based on order history.
- **Payment & purchase:** select delivery address; initiate payment with the right option; ~~redeem gift points~~ (descoped by the user, see decisions).
- **Payment screen:** initiate payment with the right option; complete the payment.
- **Purchase confirmation:** confirmation message that clearly states the purchase is complete.

**Web UI designs provided (5 screens, brand name "Book Worm", dark theme, INR currency):** these are web layouts that must be converted to mobile. Cover/author/background images are ignored; a default placeholder image is used instead.
1. **Catalogue / Landing:** left category list (All, Romance, Mystery, Science Fiction, Fantasy, Historical, Biography, Self-help, Memoir, Travel, Cooking, Children's, Young Adult, Comics & Graphic Novels, Poetry, Drama, Science, Philosophy, Religion, Language Learning); top nav (My Orders, My Wishlist, My Writers, cart with badge, profile); search box; filters Language, Format (Paperback, eBook etc), Price Range, Sort by (Relevance default); sections *Recommended for You*, *Bestsellers this Month*, *New Launches*; each book card shows title, author link, short description, format, category/tag links, price, "Delivery by <date>".
2. **Product detail:** breadcrumb; front/back cover; title, author, tagline, publisher, format, tags, price, delivery date; Add to Cart and Add to Wishlist; language, rating (stars), copies sold; About the writer (photo, bio); Reviews (write a review, up to 100 characters, star rating, Submit; list of reviews); *Related Reads* list.
3. **Shopping cart + checkout:** cart lines with quantity stepper; Address form (Use Saved Address checkbox, first/last name, address lines, email, city, pin, phone with country code, state, country); Grand Total panel (price for N items, tax, delivery charges, Apply Coupon, discount, total amount, Pay Now).
4. **Complete Payment:** payable amount; payment method tabs Credit Card, Debit card, UPI, Wallet; card form (number, name on card, CVV, expiry MM/YYYY); Pay Now.
5. **Purchase success:** success check, "Your purchase of the following reads is successful", purchased items, Continue your Shopping.

**Scope impact of the designs (additions to the feature description and diagram):**
- Now in scope with dedicated screens: Wishlist, Writers (authors list/detail), Reviews and ratings, search with Language/Format/Price/Sort filters, coupon entry, saved addresses, payment methods Credit/Debit/UPI/Wallet, tax and delivery charges, estimated delivery date.
- Gift points redemption is in the written feature description but is **descoped by the user**: no earned points and no gift points (no ledger, no toggle, no API).
- Order history with Buy It Again is in the feature description but has no design; it is designed from scratch in the mobile layout (My Orders).
- Sign-in/guest entry has no design; it is designed from scratch.
- Design inconsistencies: totals differ (cart ₹470, payment screen ₹580) and the "Sells 145 copies sold" label. **User decision:** these values are placeholders; the backend computes the total.

**Pricing decisions (confirmed by the user):**
- Tax: standard flat tax on all books, prices exclusive of tax, tax computed on (subtotal − discount). Seeded at 18.00% (assumed value for "standard"; one seed value to change if needed).
- Discount: flat ₹100 off, implemented as one seeded coupon `FLAT100` applied through the Apply Coupon field (discount never exceeds subtotal).
- Delivery: free for all; delivery/shipping charge is always 0. The shipping rate table only provides the estimated delivery days for "Delivery by".
- Total = subtotal + tax + 0 − discount.
- No earned points and no gift points.

**Web → mobile conversion rules (iOS):**
- Top nav → bottom `TabView`: Home, Browse (categories), Wishlist, Orders, Profile. Cart icon with badge in the navigation bar of Home/Browse. "My Writers" reachable from Profile/Browse and from the author link.
- Left category sidebar → horizontal category chips on Home plus a full category list screen under Browse.
- Filter bar → search field plus a Filters sheet (Language, Format, Price Range) and a Sort menu.
- Three-column book grids → vertical list of horizontal sections (Recommended for You, Bestsellers this Month, New Launches) with horizontally scrolling cards.
- Product detail two-column layout → single scrolling column; Related Reads becomes a horizontal carousel; sticky bottom bar with Add to Cart / Wishlist.
- Cart + address + total on one page → Cart screen, then a Checkout screen (address, coupon, price summary), then Payment sheet, then Success screen.
- Payment tabs → segmented picker or list of methods, with form fields depending on the selected method.
- Dark theme kept; default placeholder cover image used everywhere.

**Other assumptions:**
- ICA agent: "API Testcase generator" (exact agent name to be confirmed in ICA).
- Store/catalog administration, return order, return shipment and refund remain backend capabilities and API endpoints only, with no iOS screens (not in designs or feature description).

**Proposed repo layout:**
```
bookstore/
  docs/            (data model, wireframe notes, ICA test artefacts)
  api/openapi.yaml
  backend/         (Spring Boot services)
  db/migrations/   (Flyway SQL)
  ios/BookStore/   (SwiftUI app)
  deploy/          (docker-compose, optional openshift manifests)
```

**Ordering:** 1 → 2 → 3 → 4 → 5 → 6 → 7 → 8. Each sub-task is independent enough to be reviewed on its own, but depends on the artefacts of the earlier ones.

---

## Sub-Tasks

### 1. Requirements, screen flow and data model design (manual)
- **Intent:** Turn the diagram, feature description and web designs into mobile screens and a relational model.
- **Expected Outcomes:** A reviewed doc with screen list, user stories per domain, ER diagram and table definitions.
- **Todo List:**
  1. List mobile screens: Login/Guest entry, Home (search, category chips, Recommended/Bestsellers/New Launches), Filters sheet, Browse categories, Category/brand product list, Product detail (reviews, About the writer, Related Reads), Writers list/detail, Wishlist, Cart (with recommendations from order history), Checkout (address, coupon, price summary), Payment sheet (Credit/Debit/UPI/Wallet), Purchase success, My Orders (with Buy It Again), Profile.
  2. Define user stories per domain (Member, Store, Catalog, Order, Payment, Shipping).
  3. Design entities, at minimum: `member`, `role`, `entitlement`, `member_role`, `address`, `store`, `store_policy`, `catalog`, `catalog_entitlement`, `category`, `brand`(publisher), `author`, `book`/`product` (title, description, format, language, price, ISBN, copies sold, avg rating), `product_author`, `product_category`, `product_collection` (Recommended, Bestsellers, New Launches), `product_relation` (related reads, up-sell/cross-sell), `review` (rating, text ≤100 chars), `wishlist`, `wishlist_item`, `cart`, `cart_item`, `orders`, `order_item`, `order_status_history`, `return_request`, `coupon`, `wallet`, `wallet_txn`, `payment` (method: credit card, debit card, UPI, wallet), `refund`, `shipment` (with estimated delivery date), `shipment_rate`, `return_shipment`. Card numbers/CVV are never stored.
  4. Define keys, constraints, indexes, enums (order status, payment status, shipment status).
  5. Document the recommendation approach (based on member order history – simple query on category/author co-purchase).
- **Relevant Context:** Architecture diagram and five web UI designs supplied in chat; output goes to `docs/data-model.md` (including a screen-by-screen mapping from the designs to mobile screens and API calls).
- **Status:** [x] done
- **Notes for Sub-task 2 (see `docs/data-model.md` §3):**
  - Final table list (35; `gift_point_ledger` removed after the user's decision): `member`, `role`, `entitlement`, `member_role`, `role_entitlement` (only addition to the plan list), `address`, `store`, `store_policy`, `catalog`, `catalog_entitlement`, `category`, `brand`, `author`, `product`, `product_author`, `product_category`, `product_collection`, `product_relation`, `review`, `wishlist`, `wishlist_item`, `coupon`, `cart`, `cart_item`, `orders`, `order_item`, `order_status_history`, `return_request`, `wallet`, `wallet_txn`, `payment`, `refund`, `shipment_rate`, `shipment`, `return_shipment`.
  - Naming: snake_case, singular table names (except `orders`), PK `id bigint generated always as identity` (composite PK on junction tables), `created_at`/`updated_at timestamptz` (append-only tables: `created_at` only), money `numeric(12,2)` INR.
  - Enums are `varchar` + `CHECK` (not native PG enums), UPPER_SNAKE_CASE values; order of creation must respect FK dependencies (`wallet_txn` references `payment`/`refund`; `payment` references `orders`).
  - Guests are `member` rows with `is_guest = true`; `product.search_tsv` is a generated tsvector with a GIN index; order totals have a CHECK constraint and are computed by the backend; card number/CVV/expiry are never stored (only `payment.instrument_hint`).
  - Seed needs: roles (`GUEST`, `MEMBER`, `ADMIN`), entitlements, one store (`tax_rate_pct` 18.00, return policy window), a catalog, 20 categories from the design, publishers, authors, ~30 books with collections/relations/reviews, a registered user with address/wallet/past orders (so Recommended and Buy It Again have data), coupon `FLAT100` (`FIXED`, 100.00), `shipment_rate` rows (`base_charge` 0, with `eta_days`).
  - Pricing decisions are final (see overview): flat tax, flat ₹100 coupon, free delivery (`delivery_charge`/`shipping_charge`/`base_charge` CHECK = 0), no gift points. Remaining open points in `docs/data-model.md` §5 are assumptions (e.g. eBook shipping) and need no decision.

### 2. PostgreSQL schema and seed data
- **Intent:** Make the data model executable.
- **Expected Outcomes:** Migrations create the full schema on an empty Postgres; seed data provides stores, catalogs, ~30 books, categories, brands, a registered user and coupons.
- **Todo List:**
  1. Write Flyway migrations from the approved model.
  2. Write seed migration/script.
  3. Run against a local Postgres (Docker) and verify.
- **Relevant Context:** `docs/data-model.md`; `db/migrations/`.
- **Status:** [x] done
- **Notes for Sub-task 3/4:**
  - Files: `db/migrations/V1__schema.sql` (35 tables, 100 indexes), `V2__seed_reference.sql`, `V3__seed_demo.sql`, `db/README.md`. Verified on PostgreSQL 16 (Homebrew, no Docker available on this machine) with Flyway 13 CLI on an empty DB: 3 migrations applied, exactly 35 tables, CHECKs reject `delivery_charge <> 0`, wrong order total, non-zero `shipping_charge`/`base_charge`, lowercase coupon code, second default address, second successful payment per order, guest-less member without email. Search via `search_tsv`, category listing, Buy It Again, history-based Recommended and home collections return data.
  - Connection defaults (README): `jdbc:postgresql://localhost:5432/bookworm`, user/password `bookworm`/`bookworm`, Docker image `postgres:16`. Flyway locations: `db/migrations` (backend can use `classpath:db/migration` by copying or pointing Flyway to this folder).
  - Seed ids/codes: store `BOOKWORM` (id 1, tax 18.00, RETURN policy window 7 days), catalog `MAIN` (id 1, restricted to entitlement `CATALOG_PUBLIC`, which roles GUEST/MEMBER/ADMIN all hold), roles `GUEST`=1, `MEMBER`=2, `ADMIN`=3, entitlements `CATALOG_PUBLIC`, `CATALOG_PREMIUM`, `STORE_ADMIN`, coupon `FLAT100` (id 1, FIXED 100.00, min 0), 21 categories (19 design genres + `fiction`, `non-fiction`; slugs e.g. `science-fiction`, `childrens`, `comics-graphic-novels`), 8 brands, 16 authors, 31 books (ISBN `97893` + 8-digit serial, formats incl. EBOOK/AUDIOBOOK, languages English/Hindi/Marathi), `product_collection` 19 rows, `product_relation` 30 rows, 25 reviews (avg_rating/rating_count refreshed once in the seed).
  - Demo user: `demo@bookworm.test` / `Demo@1234` (member id 1, bcrypt `$2a$10$`, role MEMBER, default address in Bengaluru/Karnataka, wallet ₹735.36, empty cart, wishlist of 2 books, 3 DELIVERED orders `BW-<yyyymmdd>-00000N` with payments CREDIT_CARD/WALLET/UPI and shipments). `reader1..5@bookworm.test` (same password) exist as review authors. Cover/photo URLs are NULL; ISBNs are synthetic.
  - `shipment_rate`: default row (state NULL) 5 days, Maharashtra 2, Karnataka 3, Delhi 3, Tamil Nadu 4; all `base_charge` 0. Backend should compute "Delivery by" as `today + eta_days` (state match, else default).
  - Backend notes: guests are `member` rows with `is_guest = true` and need a `member_role` GUEST row, a `cart`, no wallet/wishlist; `coupon.code` must be stored upper-case (CHECK); order total CHECK means the service must compute tax on (subtotal − discount) and round to 2 decimals before insert; `payment.idempotency_key` is required; seed order dates are relative to the migration run time. `V3` is demo data and should be skipped (Flyway `locations`/profile) outside demo environments.

### 3. OpenAPI specification
- **Intent:** Establish the API contract used by the backend, iOS client and test generator.
- **Expected Outcomes:** A valid `api/openapi.yaml` (OpenAPI 3.x) covering all domains, with schemas, auth scheme (bearer JWT), error model, pagination.
- **Todo List:**
  1. Draft with Bob from the data model and user stories; review manually.
  2. Endpoints by domain: Member (register, login, guest session, logout, profile, addresses, roles/entitlements, wishlist); Store (stores, catalogs, policies – admin create); Catalog (categories, brands, authors, search with language/format/price/sort filters, home sections Recommended/Bestsellers/New Launches, product detail, related reads, reviews list/create, recommendations, up/cross-sell); Cart and Order (cart items, apply coupon, price summary with tax/free delivery/discount, checkout, confirm, cancel, return, history, Buy It Again); Payment (pay by card/UPI/wallet, confirm, refund, wallet balance, gift); Shipping (rate, ETA/delivery date, return shipment).
  3. Lint/validate the spec (e.g. Spectral or an online validator).
- **Relevant Context:** `api/openapi.yaml`.
- **Status:** [x] done
- **Notes for Sub-task 4/5/6:**
  - Files: `api/openapi.yaml` (OpenAPI 3.0.3, 60 operations, 46 paths, base `/api/v1`, server `http://localhost:8080/api/v1`), `api/README.md`, `api/redocly.yaml` (lint config: recommended rules, localhost server allowed). Validated with `npx @redocly/cli lint api/openapi.yaml --config api/redocly.yaml`: no errors/warnings; operationIds unique; all `$ref`s resolve.
  - Endpoints by tag: **Auth** `POST /auth/register|login|guest|logout`. **Member** `GET|PUT /members/me`, `GET|POST /members/me/addresses`, `GET|PUT|DELETE /members/me/addresses/{addressId}`, `GET /wishlist`, `PUT|DELETE /wishlist/items/{productId}`. **Store** public `GET /stores/{storeId}/policies`; admin `GET|POST /admin/stores`, `GET|PUT /admin/stores/{storeId}`, `GET|POST /admin/stores/{storeId}/catalogs`, `PUT /admin/catalogs/{catalogId}`, `GET|POST /admin/stores/{storeId}/policies`, `PUT /admin/policies/{policyId}`. **Catalog** `GET /categories|/brands|/authors|/authors/{id}|/products|/products/{id}|/products/{id}/related|/products/{id}/reviews|/home`, `POST /products/{id}/reviews`. **Cart** `GET /cart`, `POST /cart/items`, `PATCH|DELETE /cart/items/{itemId}`, `POST /cart/items/from-order/{orderId}`, `PUT|DELETE /cart/coupon`, `GET /cart/summary?addressId=`, `GET /cart/recommendations`. **Order** `POST|GET /orders`, `GET /orders/buy-again`, `GET /orders/{id}`, `POST /orders/{id}/cancel`, `POST|GET /orders/{id}/returns`, `GET /orders/{id}/status-history`. **Payment** `POST /orders/{id}/payments` (Idempotency-Key), `GET /payments/{id}`, `POST /payments/{id}/refunds` (admin), `GET /wallet`, `GET /wallet/transactions`. **Shipping** `GET /shipping/estimate?state=&pincode=`, `GET /orders/{id}/shipment`, `GET /returns/{returnRequestId}/shipment`.
  - Auth/guest rules (also in `x-access` per operation): `PUBLIC` = `security: []`; `OPTIONAL_AUTH` = token optional (catalog reads, entitlements and personalisation; anonymous treated as `GUEST`); `SESSION` = guest or member; `MEMBER` = registered only (wishlist, reviews create, wallet, buy-again, returns, profile update) and guests get `403 GUEST_NOT_ALLOWED`; `ADMIN` = `/admin/**` and refunds. Guests may use cart, addresses, create orders and pay by card/UPI. JWT bearer; `POST /auth/guest` returns the same `AuthResponse` as login.
  - Error conventions: every error is `Error {code, message, details[{field,message}], traceId}`. Codes documented in `components/responses`: 400 `VALIDATION_FAILED`; 401 `UNAUTHORIZED`/`INVALID_CREDENTIALS`; 403 `FORBIDDEN`/`GUEST_NOT_ALLOWED`/`ADMIN_REQUIRED`; 404 `NOT_FOUND` (also for other members' resources); 409 `EMAIL_ALREADY_REGISTERED`, `ALREADY_REVIEWED`, `ORDER_NOT_PAYABLE`, `ORDER_NOT_CANCELLABLE`, `OUT_OF_STOCK`, `IDEMPOTENCY_KEY_REUSED`, `REFUND_EXCEEDS_PAYMENT`; 422 `COUPON_INVALID`, `CART_EMPTY`, `INSUFFICIENT_WALLET_BALANCE`, `RETURN_WINDOW_EXPIRED`, `RETURN_QUANTITY_EXCEEDED`. Pagination is 0-based `page`/`size` (max 100) with `{content,page,size,totalElements,totalPages}`.
  - DTO naming (schemas, camelCase fields): `ProductSummary` (card: price, format, `authors[]`, `categories[]`, `brand`, `avgRating`, `ratingCount`, `deliveryBy`, `available`) and `ProductDetail` (adds description, backCoverUrl, publishedOn, copiesSold, inWishlist), `Cart`/`CartItem`/`CartSummary`, `Order`/`OrderSummary`/`OrderItem`, `Payment`, `PaymentRequest` (oneOf `CardPaymentRequest`|`UpiPaymentRequest`|`WalletPaymentRequest`, discriminator `method`), `Refund`, `Wallet`/`WalletTransaction`, `Shipment`/`ReturnShipment`/`ShippingEstimate`, `ReturnRequest`/`ReturnRequestCreate`, `Address`/`AddressRequest`, `MemberProfile`/`AuthResponse`, `Store`/`Catalog`/`StorePolicy`, `Review`, `HomeSections`, `BuyAgainItem`, `AddFromOrderResult{cart,skippedItems}`; page types `ProductPage`, `OrderPage`, `ReviewPage`, `AuthorPage`, `BuyAgainPage`, `WalletTransactionPage`. Enums mirror the DB CHECK values.
  - Decisions made while drafting (for review): `PUT /members/me/addresses/{id}` creates a new row and soft-deletes the old one, so the returned `id` may differ; `deliveryCharge`/`shippingCharge` are typed `enum: [0]`; sort values `RELEVANCE|PRICE_ASC|PRICE_DESC|RATING_DESC|NEWEST|BESTSELLING`; `/cart/items/from-order/{orderId}` is under Cart tag; `POST /orders` leaves the cart intact until payment succeeds; a gateway decline returns `201` with `status=FAILED` and the order stays `PENDING_PAYMENT`; idempotent replay returns `200`; no separate "confirm" endpoint (payment success confirms the order); wallet top-up/gift has no endpoint (no screen); `GET /shipping/estimate` accepts `state` and/or `pincode` (pincode to state lookup is best effort, falls back to the default rate); `GET /products` `category`/`brand`/`author` are ids.
  - Security reminder for implementation: card fields are `writeOnly` and must never be logged (mask request bodies of the payments endpoint in logging filters).

### 4. Backend services (IBM Bob)
- **Intent:** Implement the domains against the spec and schema.
- **Expected Outcomes:** Running Spring Boot app exposing all spec endpoints, passing unit/integration tests, with Swagger UI served.
- **Todo List:**
  1. Scaffold project, Postgres config, Flyway, security (JWT, guest vs registered, role/entitlement checks).
  2. Implement modules in order: Member → Store → Catalog → Cart/Order → Payment (mock gateway interface) → Shipping (mock rate/ETA calculator).
  3. Order flow rules: status transitions, flat tax and ₹100 coupon pricing, free delivery, cancel/return handling, refund trigger; Buy It Again (re-add items from a past order to the cart); recommendations from order history for the cart.
  4. Unit tests for business rules; integration tests (Testcontainers Postgres) for key flows.
  5. Verify conformance of implementation to `openapi.yaml`.
- **Relevant Context:** `backend/`, `api/openapi.yaml`, `db/migrations/`.
- **Status:** [x] done
- **Notes for Sub-task 5/6/7:**
  - Code: `backend/` (Spring Boot 3.3.5, Java 21, Maven, `NamedParameterJdbcTemplate`, jjwt, springdoc); full guide in `backend/README.md`. Layered per module (`member`, `store`, `catalog`, `order`, `payment`, `shipping`: controller/service/repository/dto). All 60 operations / 46 paths of `openapi.yaml` are implemented; generated `/v3/api-docs` paths and methods were compared with the spec and match exactly (no missing or extra operations).
  - Base URL `http://localhost:8080/api/v1`; Swagger UI `http://localhost:8080/swagger-ui.html`; OpenAPI JSON `/v3/api-docs`; health `/actuator/health` (these three are outside `/api/v1`).
  - Environment: Docker NOT available, so no Testcontainers; local Homebrew PostgreSQL 16 is used (role/db `bookworm`, plus `bookworm_test` for integration tests). JDK 21 and Maven were installed with `brew install openjdk@21 maven`; set `JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home` because Homebrew's Maven defaults to a newer JDK (system `java` is 17).
  - Run: `cd backend && mvn spring-boot:run` (Flyway applies `../db/migrations` on startup, so start from `backend/` or set `FLYWAY_LOCATIONS`). Env vars: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_TTL_SECONDS`, `SERVER_PORT`, `FLYWAY_LOCATIONS`, `APP_TIMEZONE`, `RETURNS_AUTO_APPROVE`. Tests: `mvn test` (35 unit tests) and `mvn verify` (+22 integration tests on `bookworm_test`, which is wiped and re-migrated each run); both green.
  - Auth flow for the iOS client: `POST /auth/guest` (no body) or `POST /auth/login` `{email,password}` or `POST /auth/register` returns `{accessToken, tokenType:"Bearer", expiresIn, member}` (token valid 24 h by default); send `Authorization: Bearer <token>`. Demo login `demo@bookworm.test` / `Demo@1234` (wallet 735.36, 3 DELIVERED orders, Buy It Again returns data). Coupon `FLAT100`. No admin is seeded: start with `BOOKWORM_ADMIN_EMAIL` and `BOOKWORM_ADMIN_PASSWORD` to create one (tests use `admin@bookworm.test` / `Admin@1234`).
  - Mock payment rules (`POST /orders/{id}/payments`, header `Idempotency-Key` 8-64 chars, mandatory): card number ending `0000` is declined (`201`, `status=FAILED`, `failureReason="Card declined by issuer"`, order stays `PENDING_PAYMENT`, pay again with a NEW key); expired card declined ("Card expired"); UPI id starting `fail@` declined; every other card/UPI succeeds (`gatewayRef=MOCK-XXXXXX`, order `CONFIRMED`, stock decremented, cart emptied, shipment created with ETA from `shipment_rate`); `WALLET` for members only (guest `403 GUEST_NOT_ALLOWED`, short balance `422 INSUFFICIENT_WALLET_BALANCE`); replay with same key/order/method/instrument returns `200` with the original payment, different request `409 IDEMPOTENCY_KEY_REUSED`. Card, CVV, expiry and UPI id are never stored or logged (masked `instrumentHint` only). Use expiry year 2099 or similar for "valid" test cards. Verified pricing example: 2 x 349 + 399 = 1097, FLAT100, tax 179.46, total 1176.46.
  - Decisions / ambiguities resolved (for review): (1) Logout = token invalidation via an in-memory `jti` deny-list (per instance, lost on restart). (2) Return requests are auto-approved on creation (`RETURNS_AUTO_APPROVE=true`) and the return shipment is scheduled immediately because the contract has no approval/carrier endpoints; order moves to `RETURN_REQUESTED`; the return is completed by an admin `POST /payments/{id}/refunds` with `returnRequestId` (restocks items, request `REFUNDED`, order `RETURNED`). There is no endpoint to move orders to `SHIPPED`/`DELIVERED` (no carrier API in the contract), so those states only come from seed data or direct DB updates (the integration tests simulate delivery in the DB). (3) Idempotency has no stored body hash: a replay is "same key + same order + same method + same masked instrument hint", otherwise `409`. (4) Guests are real `member` rows with role GUEST; `POST /orders`, cart and payment work for guests, and a guest's order history is tied to that token's member id. (5) PIN code to state in `GET /shipping/estimate` is a best-effort 2-digit prefix map (Delhi, Maharashtra, Karnataka, Tamil Nadu), otherwise the default 5-day rate. (6) Access rules other than `/admin/**` are enforced in services (401 `UNAUTHORIZED` / 403 `GUEST_NOT_ALLOWED` use the Error model); `/admin/**` is guarded in the security filter chain (403 `ADMIN_REQUIRED`). (7) Order status `RETURN_REQUESTED -> DELIVERED` exists in the state machine but no endpoint triggers it. (8) A paid-order cancel refunds the full payment (gateway mock or wallet credit), restores stock and `copies_sold`, cancels the shipment and decrements the coupon use count.
  - Known gaps: no Testcontainers (Docker unavailable); no real carrier or gateway; wallet top-up/gift has no endpoint (matches the spec); deny-list not shared across instances; `reader*` seed members cannot be assumed to have orders; the DB migrations were not changed and no migration bug was found. Test data created by manual curl runs on `bookworm` stays in that dev database (drop and recreate it to reset).

### 5. iOS SwiftUI app (Bob vibe coding)
- **Intent:** Build the mobile UI by converting the five web designs to iOS using the conversion rules in the overview.
- **Expected Outcomes:** App runs in the iOS Simulator against the local backend; user can enter as guest or log in, search/filter/browse books, view product detail and reviews, wishlist, add to cart, enter address, apply coupon, pay, see the success screen, and view order history with Buy It Again. Dark theme, default placeholder cover images.
- **Todo List:**
  1. Create Xcode SwiftUI project (MVVM), networking layer (URLSession, async/await) generated/aligned with the OpenAPI spec, token storage in Keychain.
  2. Build `TabView` shell (Home, Browse, Wishlist, Orders, Profile) and screens in flow order: Login/Guest → Home (search, chips, three sections, filters sheet, sort) → Browse/category list → Product detail (reviews, writer, related reads) → Wishlist and Writers → Cart with recommendations → Checkout (address, coupon, summary) → Payment sheet (Credit/Debit/UPI/Wallet) → Purchase success → My Orders with Buy It Again.
  3. Iterate each screen via prompts to Bob (vibe coding); record prompts used for the demo.
  4. Handle loading/error states and entitlement-based catalog display.
  5. Basic SwiftUI previews and unit tests for view models.
- **Relevant Context:** `ios/BookStore/`, `api/openapi.yaml`.
- **Status:** [x] done
- **Notes for Sub-tasks 6–7:**
  - Code location: `ios/BookStore/` (xcodegen `project.yml` + generated `.xcodeproj`). All 15 screens S1–S15 implemented in MVVM with `@Observable` view models.
  - Build: `xcodebuild build` → **BUILD SUCCEEDED** (Xcode 26.2, iOS 17.0 simulator target, Swift 5 mode, `SWIFT_STRICT_CONCURRENCY=minimal`).
  - Tests: `xcodebuild test` → **15 tests passed** (FormatterTests, ThemeTests, PriceSummaryTests, APIClientDecodingTests, ProductFilterTests). One compile error fixed: test file needed `import SwiftUI`.
  - Bug fixed during run: `APIClient.request(_:)` used `URL.appendingPathComponent` which percent-encodes `?`, turning `/home?limit=10` into `/home%3Flimit=10` → 404. Fixed with `buildURL(_:)` using `URLComponents`.
  - End-to-end verified via `curl` against local PostgreSQL + Spring Boot: guest session → browse → cart → FLAT100 coupon (subtotal 349, discount 100, tax 44.82, total 293.82) → address → order `PENDING_PAYMENT` → payment `SUCCESS` (VISA ****1111, order `CONFIRMED`, shipment ETA computed) → decline path (card …0000 → `FAILED`, order stays `PENDING_PAYMENT`) all correct.
  - Home screen confirmed in simulator screenshot (search field, category chips All/Romance/Mystery/Science Fiction, Recommended for You carousel with real data, Bestsellers this Month carousel).
  - Known gaps: `xcrun simctl` in Xcode 26.2 has no `input tap` subcommand; Simulator UI tap automation requires System Events accessibility permission (not granted). All screens verified via `#Preview` and API; full purchase flow verified via `curl`. Wallet top-up and return screens are API-only per spec (no screens required).
  - Sub-task 6 (ICA test cases): feed `api/openapi.yaml` and `docs/data-model.md §2` user stories to the ICA "API Testcase generator" agent.
  - Sub-task 7 (containerization): write `deploy/Dockerfile` + `docker-compose.yml`; the backend already reads `DB_URL`/`DB_USER`/`DB_PASSWORD`/`JWT_SECRET` from env vars; iOS app base URL can be overridden in `APIClient.init`.

### 6. AI-generated test cases (ICA agent)
- **Intent:** Use an ICA agent to generate test cases and show AI-augmented testing.
- **Expected Outcomes:** Generated API test cases per domain (functional, negative, boundary) stored in `docs/tests/`, with a subset automated and executed.
- **Todo List:**
  1. Choose the ICA agent (API Testcase generator) and feed it `openapi.yaml` and user stories.
  2. Review and prune generated cases; record the agent's input/output.
  3. Convert a selected subset to executable tests (e.g. REST-assured or Postman/Newman collection) and run against the local stack.
  4. Report pass/fail and defects found.
- **Relevant Context:** `api/openapi.yaml`, `docs/tests/`.
- **Status:** [ ] pending

### 7. Containerization and local deployment readiness
- **Intent:** Make the full stack start with one command.
- **Expected Outcomes:** `docker compose up` brings up Postgres (migrated and seeded) and backend; iOS app connects to it; README with run steps and health checks.
- **Todo List:**
  1. Backend Dockerfile; compose file with Postgres volume and healthchecks.
  2. Externalize config via environment variables (DB URL, JWT secret).
  3. Smoke test the end-to-end flow (guest → browse → cart → pay → shipment).
  4. Write README (prerequisites, run, test, troubleshooting).
- **Relevant Context:** `deploy/`, `backend/`.
- **Status:** [ ] pending

### 8. Optional cloud deployment (ROSA / ROKS)
- **Intent:** Deploy to OpenShift if a cluster is available.
- **Expected Outcomes:** Backend and Postgres running on the cluster, reachable via a Route, iOS app configurable to the cloud URL.
- **Todo List:**
  1. Confirm cluster access (ROSA or ROKS); skip this sub-task if none.
  2. Create manifests (Deployment, Service, Route, Secret/ConfigMap, PVC or managed Postgres).
  3. Push image to a registry accessible by the cluster; deploy; verify health and smoke test.
- **Relevant Context:** `deploy/openshift/`.
- **Status:** [ ] pending
