# Book Worm – Requirements, Screen Flow and Data Model

Status: draft for review (Sub-task 1). Target DB: PostgreSQL 15+. No migrations or code yet (Sub-task 2 onwards).

Sources: `bookstore-plan.md` (architecture diagram, feature description, 5 web designs, web → iOS conversion rules).

API paths below are **indicative** (prefix `/api/v1`); the final contract is defined in Sub-task 3 (`api/openapi.yaml`).

---

## 1. Mobile screens and design mapping

### 1.1 Screen list

| # | iOS screen | Location | Source |
|---|-----------|----------|--------|
| S1 | Login / Guest entry | Entry (before tabs) | No design |
| S2 | Home (search, category chips, Recommended / Bestsellers / New Launches) | Tab: Home | Design 1 |
| S3 | Filters sheet (Language, Format, Price Range) + Sort menu | Sheet from S2/S5 | Design 1 |
| S4 | Browse categories (full category list, brands) | Tab: Browse | Design 1 (left sidebar) |
| S5 | Product list (by category / brand / author / search results) | Pushed from S2/S4/S8 | Design 1 |
| S6 | Product detail (cover, info, reviews, About the writer, Related Reads) | Pushed | Design 2 |
| S7 | Writers list | From Profile/Browse | Design 1 nav "My Writers" |
| S8 | Writer detail (bio, books) | Pushed from S6/S7 | Design 2 (About the writer) |
| S9 | Wishlist | Tab: Wishlist | Design 1/2 |
| S10 | Cart (lines, quantity stepper, recommendations from order history) | Cart icon (nav bar of Home/Browse) | Design 3 |
| S11 | Checkout (address, coupon, price summary) | Pushed from S10 | Design 3 |
| S12 | Payment sheet (Credit / Debit / UPI / Wallet) | Sheet from S11 | Design 4 |
| S13 | Purchase success | Full-screen after payment | Design 5 |
| S14 | My Orders (history, order detail, Buy It Again) | Tab: Orders | No design |
| S15 | Profile (saved addresses, wallet, My Writers, logout) | Tab: Profile | No design |

Tabs: Home, Browse, Wishlist, Orders, Profile. Return order, return shipment, refund and store/catalog admin are API only (no screens).

### 1.2 Screen flow

```mermaid
flowchart LR
  S1[S1 Login/Guest] --> S2[S2 Home]
  S2 --> S3[S3 Filters]
  S2 --> S5[S5 Product list]
  S4[S4 Browse] --> S5
  S5 --> S6[S6 Product detail]
  S2 --> S6
  S6 --> S8[S8 Writer detail]
  S7[S7 Writers] --> S8
  S6 --> S10[S10 Cart]
  S9[S9 Wishlist] --> S6
  S10 --> S11[S11 Checkout]
  S11 --> S12[S12 Payment sheet]
  S12 --> S13[S13 Success]
  S13 --> S2
  S14[S14 My Orders] -- Buy It Again --> S10
  S15[S15 Profile] --> S7
```

### 1.3 Design → iOS screen → API calls

Conversion rules applied: top nav → bottom `TabView`; left sidebar → category chips + Browse list; filter bar → search + Filters sheet + Sort menu; 3-column grids → horizontal sections; two-column detail → single column with sticky bottom bar; cart + address + total page → Cart → Checkout → Payment sheet → Success; payment tabs → segmented picker. Images are ignored; a placeholder cover is used (`cover_url`/`photo_url` stay nullable).

| Web design | iOS screen(s) | Web element → mobile treatment | API calls |
|-----------|---------------|-------------------------------|-----------|
| **1. Catalogue / Landing** | S2, S3, S4, S5 | Category sidebar → chips on S2 and list on S4 | `GET /categories` |
| | | Search box → search field | `GET /products?q=` |
| | | Language/Format/Price/Sort → S3 sheet + sort menu | `GET /products?q&category&brand&author&language&format&minPrice&maxPrice&sort&page` |
| | | Sections Recommended / Bestsellers / New Launches → horizontal carousels | `GET /home` (three sections; Recommended is personalised from order history, falls back to the curated collection) |
| | | Card: title, author link, description, format, tags, price, "Delivery by" | Fields of the product summary (`delivery_by` computed by backend from the shipping rate) |
| | | Nav: My Orders, My Wishlist, My Writers, cart badge, profile → tabs / nav bar | `GET /cart` (badge count), `GET /brands` |
| **2. Product detail** | S6, S8 | Two columns → single column; Related Reads → carousel | `GET /products/{id}`, `GET /products/{id}/related?type=RELATED` |
| | | Add to Cart / Add to Wishlist → sticky bottom bar | `POST /cart/items`, `PUT /wishlist/items/{productId}`, `DELETE /wishlist/items/{productId}` |
| | | Rating, copies sold | Part of `GET /products/{id}` (`avg_rating`, `rating_count`, `copies_sold`) |
| | | About the writer | `GET /authors/{id}` (also `GET /authors` for S7) |
| | | Reviews list, write a review (≤100 chars, stars) | `GET /products/{id}/reviews`, `POST /products/{id}/reviews` (registered members only) |
| **3. Cart + checkout** | S10, S11 | Cart lines + quantity stepper | `GET /cart`, `PATCH /cart/items/{itemId}`, `DELETE /cart/items/{itemId}` |
| | | Recommendations (feature text) | `GET /cart/recommendations` |
| | | Address form, "Use Saved Address" | `GET /members/me/addresses`, `POST /members/me/addresses` |
| | | Apply Coupon (the flat ₹100 discount is the seeded coupon `FLAT100`) | `PUT /cart/coupon`, `DELETE /cart/coupon` |
| | | Grand Total panel (price, tax, delivery = free, discount, total) | `GET /cart/summary?addressId=` (all amounts computed on backend; delivery charge is always 0; shipping rate gives only the delivery date) |
| | | Pay Now (on S11) | `POST /orders` (creates order `PENDING_PAYMENT` from cart + address) |
| **4. Complete Payment** | S12 | Method tabs → segmented picker; forms vary by method | `GET /orders/{id}`, `GET /wallet` (Wallet option shows balance) |
| | | Card form (number, name, CVV, expiry) → sent only to the (mock) gateway; **never persisted or logged** | `POST /orders/{id}/payments` `{method, ...instrument}` |
| **5. Purchase success** | S13 | Success check, purchased items, Continue Shopping → S2 | `GET /orders/{id}` (items, payment, shipment ETA) |
| *No design* | S1 | Login, register, continue as guest | `POST /auth/register`, `POST /auth/login`, `POST /auth/guest`, `POST /auth/logout` |
| *No design* | S14 | Order list, detail, Buy It Again | `GET /orders`, `GET /orders/{id}`, `GET /orders/buy-again`, `POST /cart/items/from-order/{orderId}`, `POST /orders/{id}/cancel` |
| *No design* | S9 | Wishlist list | `GET /wishlist` |
| *No design* | S15 | Profile, addresses, wallet | `GET/PUT /members/me`, `/members/me/addresses`, `GET /wallet` |

API-only capabilities (no screen): `POST /orders/{id}/returns`, return shipment, `POST /payments/{id}/refunds`, store/catalog/policy admin (`/admin/...`), `GET /stores/{id}/policies`, wallet top-up / gift.

---

## 2. User stories

Roles: **Guest** (limited session), **Member** (registered), **Admin** (store administration).

### Member
- As a guest, I can enter the app without registering so that I can browse and buy.
- As a visitor, I can register and log in so that my cart, wishlist and orders are kept.
- As a member, I can log out so that my session ends.
- As a member, I can manage saved addresses so that checkout is faster.
- As a member, my role and entitlements decide which catalogs I can see.
- As a member, I can keep a wishlist and write reviews; a guest cannot.

### Store
- As an admin, I can create a store and its policies (return, shipping) so that customers see the rules.
- As an admin, I can create catalogs and assign which entitlements may see each catalog.
- As an admin, I can add books, authors, publishers, categories and curated collections.
- As a customer, I can read the store's return policy before buying.

### Catalog
- As a user, I can browse books by category and publisher (brand) within catalogs I am entitled to.
- As a user, I can search and filter by language, format, price range and sort the results.
- As a user, I can open a book to see description, rating, reviews, author bio and Related Reads.
- As a user, I see Recommended for You, Bestsellers this Month and New Launches on Home.
- As a member, I get recommendations based on my order history.
- As a user, I see up-sell and cross-sell suggestions for the books I look at or have in the cart.

### Order
- As a user, I can add, change and remove books in my cart.
- As a user, I can apply a coupon (flat ₹100 off) and see a price summary (price, tax, delivery = free, discount, total) before paying.
- As a user, I can pick a saved address or enter a new one at checkout.
- As a user, I can place an order, and cancel it before it ships.
- As a member, I can see my order history and use **Buy It Again** to re-add past items to my cart.
- As a member, I can request a return for a delivered order within the policy window.

### Payment
- As a user, I can pay by Credit card, Debit card, UPI or Wallet.
- As a user, I see a clear confirmation (or failure with a retry) after paying.
- As a member, I can see my wallet balance and pay from it.
- As a member, I receive a refund for a cancelled or returned order.
- As the business, I never store card number or CVV.

### Shipping
- As a user, I see that delivery is free and an estimated "Delivery by" date for my address.
- As a member, I can see the shipment status and estimated delivery date of my order.
- As a member, I get a return shipment created when a return is approved.

---

## 3. Data model (PostgreSQL)

### 3.1 Conventions
- Tables and columns: `snake_case`, singular names. The order table is `orders` because `order` is a reserved word.
- PK: `id bigint generated always as identity`, except pure junction tables (composite PK, no `id`).
- **std** = `created_at timestamptz not null default now()` and `updated_at timestamptz not null default now()`. Append-only tables (history, ledger, txn) have only `created_at`.
- Money: `numeric(12,2)`, currency fixed to `INR` (store-level `currency` column, default `'INR'`). Never `float`.
- Enums: `varchar` + `CHECK (col IN (...))` instead of native PG enum types, so values can be added by a plain Flyway migration. Values are UPPER_SNAKE_CASE (section 3.4).
- FKs are `ON DELETE RESTRICT` unless stated; junction rows and carts `ON DELETE CASCADE`. Every FK column is indexed.
- Guests are `member` rows with `is_guest = true` (role `GUEST`, no email/password), so cart and orders always have a `member_id`. Wishlist and reviews are blocked for guests in the service layer.
- Only addition to the plan's entity list: `role_entitlement` (links roles to entitlements; otherwise `entitlement` would be unreachable from a member).
- Addresses referenced by an order are never updated; editing creates a new row and soft-deletes (`deleted_at`) the old one.
- **Security: card number, CVV and expiry are never stored, logged or returned.** They exist only in the request to the (mock) gateway. `payment` keeps only a masked hint.

### 3.2 ER diagram

```mermaid
erDiagram
  member ||--o{ member_role : has
  role ||--o{ member_role : grants
  role ||--o{ role_entitlement : has
  entitlement ||--o{ role_entitlement : in
  member ||--o{ address : owns
  store ||--o{ store_policy : defines
  store ||--o{ catalog : owns
  store ||--o{ shipment_rate : sets
  store ||--o{ orders : receives
  catalog ||--o{ catalog_entitlement : restricted_by
  entitlement ||--o{ catalog_entitlement : unlocks
  catalog ||--o{ product : lists
  brand ||--o{ product : publishes
  product ||--o{ product_author : written_by
  author ||--o{ product_author : writes
  product ||--o{ product_category : in
  category ||--o{ product_category : groups
  product ||--o{ product_collection : featured_in
  product ||--o{ product_relation : relates
  product ||--o{ review : reviewed_in
  member ||--o{ review : writes
  member ||--|| wishlist : has
  wishlist ||--o{ wishlist_item : contains
  product ||--o{ wishlist_item : saved_as
  member ||--|| cart : has
  cart ||--o{ cart_item : contains
  product ||--o{ cart_item : added_as
  coupon |o--o{ cart : applied_to
  member ||--o{ orders : places
  address ||--o{ orders : ships_to
  coupon |o--o{ orders : redeemed_in
  orders ||--o{ order_item : contains
  product ||--o{ order_item : sold_as
  orders ||--o{ order_status_history : tracks
  orders ||--o{ return_request : has
  order_item ||--o{ return_request : returned_in
  member ||--|| wallet : has
  wallet ||--o{ wallet_txn : records
  orders ||--o{ payment : paid_by
  payment ||--o{ refund : refunded_by
  return_request |o--o{ refund : triggers
  payment |o--o{ wallet_txn : debits
  refund |o--o{ wallet_txn : credits
  orders ||--o| shipment : shipped_as
  return_request ||--o| return_shipment : collected_by
  shipment ||--o{ return_shipment : original_of
```

### 3.3 Tables

Notation: `PK`, `FK→table`, `UQ` unique, `NN` not null, `std` = created_at/updated_at (see 3.1). Types are PostgreSQL.

#### Member domain

**member** – guests and registered users
| Column | Type | Constraints |
|---|---|---|
| id | bigint | PK |
| email | varchar(255) | UQ on `lower(email)` (partial: where not null) |
| password_hash | varchar(100) | bcrypt; null for guests |
| first_name, last_name | varchar(80) | |
| phone | varchar(20) | |
| is_guest | boolean | NN default false |
| status | varchar(20) | NN default `ACTIVE`; CHECK `ACTIVE`/`DISABLED` |
| std | | |

CHECK: `is_guest OR (email IS NOT NULL AND password_hash IS NOT NULL)`.

**role** – `id` PK; `code` varchar(30) UQ NN (`GUEST`, `MEMBER`, `ADMIN`); `name` varchar(60) NN.
**entitlement** – `id` PK; `code` varchar(50) UQ NN (e.g. `CATALOG_PUBLIC`, `CATALOG_PREMIUM`); `description` varchar(255).
**member_role** – PK(`member_id` FK→member CASCADE, `role_id` FK→role).
**role_entitlement** – PK(`role_id` FK→role CASCADE, `entitlement_id` FK→entitlement).

**address**
| Column | Type | Constraints |
|---|---|---|
| id | bigint | PK |
| member_id | bigint | FK→member NN CASCADE |
| first_name, last_name | varchar(80) | NN |
| line1 | varchar(200) | NN |
| line2 | varchar(200) | |
| city, state, country | varchar(80) | NN |
| postal_code | varchar(12) | NN |
| phone_country_code | varchar(6) | NN default `+91` |
| phone | varchar(20) | NN |
| email | varchar(255) | |
| is_default | boolean | NN default false; partial UQ (member_id) where is_default and deleted_at is null |
| deleted_at | timestamptz | soft delete |
| std | | |

#### Store domain

**store** – `id` PK; `code` varchar(30) UQ NN; `name` varchar(120) NN; `currency` char(3) NN default `INR`; `tax_rate_pct` numeric(5,2) NN default 0 CHECK 0..100 (single flat standard tax rate; seeded as 18.00, see open points); `status` varchar(20) NN default `ACTIVE`; std.
**store_policy** – `id` PK; `store_id` FK→store NN CASCADE; `policy_type` NN CHECK `RETURN`/`SHIPPING`/`PRIVACY`; `title` varchar(150) NN; `body` text NN; `return_window_days` int CHECK ≥0 (used when type is `RETURN`); `is_active` boolean NN default true; std; UQ(`store_id`, `policy_type`).
**catalog** – `id` PK; `store_id` FK→store NN; `code` varchar(30) NN; `name` varchar(120) NN; `is_active` boolean NN default true; std; UQ(`store_id`, `code`).
**catalog_entitlement** – PK(`catalog_id` FK→catalog CASCADE, `entitlement_id` FK→entitlement). A catalog with no rows is visible to everyone; otherwise the member's role entitlements must intersect.

#### Catalog domain

**category** – `id` PK; `parent_id` FK→category (self, nullable); `name` varchar(80) NN; `slug` varchar(80) UQ NN; `sort_order` int NN default 0. "All" is a UI concept, not a row.
**brand** (publisher) – `id` PK; `name` varchar(120) UQ NN; `slug` varchar(120) UQ NN.
**author** – `id` PK; `name` varchar(120) NN; `bio` text; `photo_url` varchar(500) (nullable, placeholder used); std; index on `lower(name)`.

**product** (book)
| Column | Type | Constraints |
|---|---|---|
| id | bigint | PK |
| catalog_id | bigint | FK→catalog NN |
| brand_id | bigint | FK→brand NN |
| isbn | varchar(13) | UQ NN |
| title | varchar(250) | NN |
| tagline | varchar(250) | |
| description | text | |
| format | varchar(20) | NN, enum 3.4 |
| language | varchar(30) | NN default `English` |
| price | numeric(12,2) | NN CHECK ≥ 0 (tax-exclusive selling price) |
| stock_qty | int | CHECK ≥ 0; null = unlimited (eBook) |
| cover_url, back_cover_url | varchar(500) | nullable (placeholder used) |
| published_on | date | |
| copies_sold | int | NN default 0 CHECK ≥ 0 (denormalised) |
| avg_rating | numeric(2,1) | NN default 0 CHECK 0..5 (denormalised from review) |
| rating_count | int | NN default 0 |
| status | varchar(20) | NN default `ACTIVE`; CHECK `ACTIVE`/`INACTIVE` |
| search_tsv | tsvector | generated from title, tagline, description |
| std | | |

**product_author** – PK(`product_id` FK→product CASCADE, `author_id` FK→author); `sort_order` smallint NN default 0.
**product_category** – PK(`product_id` FK→product CASCADE, `category_id` FK→category). Categories also serve as the "tag" links on cards.
**product_collection** – PK(`product_id` FK→product CASCADE, `collection_type`); `collection_type` NN enum 3.4; `sort_order` int NN default 0; `valid_from`, `valid_to` date nullable.
**product_relation** – PK(`product_id` FK→product CASCADE, `related_product_id` FK→product CASCADE, `relation_type`); `relation_type` NN enum 3.4; `sort_order` int NN default 0; CHECK `product_id <> related_product_id`.
**review** – `id` PK; `product_id` FK→product NN CASCADE; `member_id` FK→member NN; `rating` smallint NN CHECK 1..5; `comment` varchar(100) NN (max 100 chars per design); std; UQ(`product_id`, `member_id`).

#### Member engagement

**wishlist** – `id` PK; `member_id` FK→member UQ NN CASCADE; std.
**wishlist_item** – PK(`wishlist_id` FK→wishlist CASCADE, `product_id` FK→product); `created_at`.

#### Order domain

**coupon** – `id` PK; `code` varchar(30) UQ NN (stored upper-case); `description` varchar(255); `discount_type` NN enum 3.4; `discount_value` numeric(12,2) NN CHECK > 0 (percent ≤ 100 enforced by CHECK when `PERCENT`); `max_discount` numeric(12,2); `min_order_amount` numeric(12,2) NN default 0; `valid_from`, `valid_to` timestamptz; `usage_limit` int (null = unlimited); `used_count` int NN default 0; `is_active` boolean NN default true; std.

**cart** – `id` PK; `member_id` FK→member UQ NN CASCADE; `coupon_id` FK→coupon; std. Cart holds no prices; totals are always recomputed.
**cart_item** – `id` PK; `cart_id` FK→cart NN CASCADE; `product_id` FK→product NN; `quantity` int NN CHECK 1..99; std; UQ(`cart_id`, `product_id`).

**orders**
| Column | Type | Constraints |
|---|---|---|
| id | bigint | PK |
| order_no | varchar(20) | UQ NN (e.g. `BW-20250101-000123`) |
| member_id | bigint | FK→member NN |
| store_id | bigint | FK→store NN |
| shipping_address_id | bigint | FK→address NN |
| coupon_id | bigint | FK→coupon |
| status | varchar(25) | NN default `PENDING_PAYMENT`, enum 3.4 |
| currency | char(3) | NN default `INR` |
| subtotal | numeric(12,2) | NN CHECK ≥ 0 |
| tax_amount | numeric(12,2) | NN CHECK ≥ 0 |
| delivery_charge | numeric(12,2) | NN default 0 CHECK = 0 (delivery is free for all) |
| coupon_discount | numeric(12,2) | NN default 0 CHECK ≥ 0 |
| total_amount | numeric(12,2) | NN CHECK ≥ 0 |
| placed_at | timestamptz | NN default now() |
| cancelled_at | timestamptz | |
| cancel_reason | varchar(255) | |
| std | | |

CHECK: `total_amount = subtotal + tax_amount + delivery_charge - coupon_discount`. All amounts are computed by the backend and snapshotted at order creation.

**order_item** – `id` PK; `order_id` FK→orders NN CASCADE; `product_id` FK→product NN; `product_title` varchar(250) NN (snapshot); `quantity` int NN CHECK > 0; `unit_price` numeric(12,2) NN CHECK ≥ 0 (snapshot); `line_total` numeric(12,2) NN CHECK = `quantity * unit_price`; UQ(`order_id`, `product_id`).
**order_status_history** – `id` PK; `order_id` FK→orders NN CASCADE; `from_status` varchar(25); `to_status` varchar(25) NN; `changed_by` bigint FK→member (null = system); `note` varchar(255); `created_at` NN. Append-only.
**return_request** – `id` PK; `order_id` FK→orders NN; `order_item_id` FK→order_item NN; `quantity` int NN CHECK > 0; `reason` varchar(255) NN; `status` NN enum 3.4; std. Service rule: quantity ≤ ordered quantity − already returned, and within the store return window.

#### Payment domain

**wallet** – `id` PK; `member_id` FK→member UQ NN; `balance` numeric(12,2) NN default 0 CHECK ≥ 0; `currency` char(3) NN default `INR`; std.
**wallet_txn** – `id` PK; `wallet_id` FK→wallet NN; `txn_type` NN enum 3.4; `amount` numeric(12,2) NN CHECK > 0; `balance_after` numeric(12,2) NN CHECK ≥ 0; `payment_id` FK→payment; `refund_id` FK→refund; `created_at` NN. Append-only. "Gift" is a `GIFT` credit.

**payment**
| Column | Type | Constraints |
|---|---|---|
| id | bigint | PK |
| order_id | bigint | FK→orders NN |
| method | varchar(20) | NN, enum 3.4 |
| status | varchar(25) | NN default `INITIATED`, enum 3.4 |
| amount | numeric(12,2) | NN CHECK > 0 (must equal `orders.total_amount`) |
| currency | char(3) | NN default `INR` |
| instrument_hint | varchar(40) | masked only, e.g. `VISA ****1234`, `ab***@upi`; nullable |
| gateway_ref | varchar(80) | gateway transaction id |
| idempotency_key | varchar(64) | UQ NN (prevents double charge on retry) |
| failure_reason | varchar(255) | |
| std | | |

Never present: card number, CVV, expiry, full UPI id, full name on card. Partial UQ(`order_id`) where `status IN ('SUCCESS','PARTIALLY_REFUNDED','REFUNDED')` → at most one successful payment per order.
**refund** – `id` PK; `payment_id` FK→payment NN; `return_request_id` FK→return_request; `amount` numeric(12,2) NN CHECK > 0; `status` NN enum 3.4; `reason` varchar(255); `gateway_ref` varchar(80); std. Service rule: sum of non-failed refunds ≤ payment amount. Cancellation refunds have no `return_request_id`.

#### Shipping domain

**shipment_rate** – `id` PK; `store_id` FK→store NN; `destination_state` varchar(80) (null = default rate); `base_charge` numeric(12,2) NN default 0 CHECK = 0 (delivery is free for all; column kept so charging can be introduced later); `eta_days` smallint NN CHECK > 0; `is_active` boolean NN default true; std; UQ(`store_id`, `coalesce(destination_state,'')`). Used for the "Delivery by" date.
**shipment** – `id` PK; `order_id` FK→orders UQ NN; `status` NN default `PENDING`, enum 3.4; `carrier` varchar(60); `tracking_no` varchar(60); `shipping_charge` numeric(12,2) NN default 0 CHECK = 0; `estimated_delivery_date` date NN; `shipped_at`, `delivered_at` timestamptz; std.
**return_shipment** – `id` PK; `return_request_id` FK→return_request UQ NN; `shipment_id` FK→shipment NN; `status` NN enum 3.4; `carrier` varchar(60); `tracking_no` varchar(60); std.

### 3.4 Enums (varchar + CHECK)

| Enum | Column(s) | Values |
|---|---|---|
| Order status | `orders.status`, `order_status_history.*_status` | `PENDING_PAYMENT`, `CONFIRMED`, `SHIPPED`, `DELIVERED`, `CANCELLED`, `RETURN_REQUESTED`, `RETURNED` |
| Payment status | `payment.status` | `INITIATED`, `SUCCESS`, `FAILED`, `PARTIALLY_REFUNDED`, `REFUNDED` |
| Payment method | `payment.method` | `CREDIT_CARD`, `DEBIT_CARD`, `UPI`, `WALLET` |
| Shipment status | `shipment.status` | `PENDING`, `PACKED`, `SHIPPED`, `OUT_FOR_DELIVERY`, `DELIVERED`, `CANCELLED` |
| Return shipment status | `return_shipment.status` | `SCHEDULED`, `PICKED_UP`, `IN_TRANSIT`, `RECEIVED` |
| Return request status | `return_request.status` | `REQUESTED`, `APPROVED`, `REJECTED`, `RECEIVED`, `REFUNDED` |
| Refund status | `refund.status` | `PENDING`, `SUCCESS`, `FAILED` |
| Product format | `product.format` | `PAPERBACK`, `HARDCOVER`, `EBOOK`, `AUDIOBOOK` |
| Collection type | `product_collection.collection_type` | `RECOMMENDED`, `BESTSELLER`, `NEW_LAUNCH` |
| Relation type | `product_relation.relation_type` | `RELATED`, `UP_SELL`, `CROSS_SELL` |
| Coupon type | `coupon.discount_type` | `PERCENT`, `FIXED` |
| Wallet txn type | `wallet_txn.txn_type` | `TOP_UP`, `GIFT`, `DEBIT`, `REFUND` |
| Policy type | `store_policy.policy_type` | `RETURN`, `SHIPPING`, `PRIVACY` |

Order lifecycle:
```mermaid
stateDiagram-v2
  [*] --> PENDING_PAYMENT
  PENDING_PAYMENT --> CONFIRMED: payment SUCCESS
  PENDING_PAYMENT --> CANCELLED: user cancel / timeout
  CONFIRMED --> CANCELLED: cancel before SHIPPED (refund)
  CONFIRMED --> SHIPPED
  SHIPPED --> DELIVERED
  DELIVERED --> RETURN_REQUESTED
  RETURN_REQUESTED --> RETURNED: return received (refund)
  RETURN_REQUESTED --> DELIVERED: return rejected
```
A failed payment leaves the order in `PENDING_PAYMENT` so the user can retry with another method.

### 3.5 Indexes (beyond PK/UQ above)

| Table | Index | Serves |
|---|---|---|
| product | GIN(`search_tsv`) | search box |
| product | (`catalog_id`, `status`), (`brand_id`), (`language`, `format`, `price`) | catalog/brand browse, filters, price sort |
| product | (`avg_rating` desc), (`published_on` desc) | sort options |
| product_category | (`category_id`, `product_id`) | category product list |
| product_author | (`author_id`) | writer detail |
| product_collection | (`collection_type`, `sort_order`) | home sections |
| product_relation | (`product_id`, `relation_type`, `sort_order`) | related reads, up/cross-sell |
| review | (`product_id`, `created_at` desc) | review list |
| cart_item | (`product_id`) | FK |
| orders | (`member_id`, `placed_at` desc), (`status`) | My Orders, ops |
| order_item | (`product_id`, `order_id`) | co-purchase, Buy It Again, popularity |
| order_item | (`order_id`) | order detail |
| order_status_history | (`order_id`, `created_at`) | timeline |
| return_request | (`order_id`) | returns per order |
| wallet_txn | (`wallet_id`, `created_at` desc) | wallet history |
| payment | (`order_id`) | order payments |
| refund | (`payment_id`) | refunds per payment |
| shipment | (`status`, `estimated_delivery_date`) | ops |
| address | (`member_id`) where `deleted_at is null` | saved addresses |

All other FK columns get a plain b-tree index.

---

## 4. Recommendation and Buy It Again approach

No ML and no extra tables; everything is read from `orders`, `order_item`, `product_category`, `product_author` and the curated `product_collection`/`product_relation`.

**Eligible orders:** the member's orders with status `CONFIRMED`, `SHIPPED` or `DELIVERED` (not `CANCELLED`/`RETURNED`). Results must respect the member's catalog entitlements and `product.status = 'ACTIVE'`, and exclude books already in the cart.

**Recommended for You (Home) and Cart recommendations** (`GET /home`, `GET /cart/recommendations`):
1. *Taste profile:* categories and authors of the member's purchased books, weighted by number of purchased items.
2. *Candidates:* active books sharing a category or author with that profile, not already purchased, scored as `3 × same-author + 1 × same-category matches`, then `avg_rating`, then `copies_sold`.
3. *Co-purchase boost (optional, same query):* books that other members bought in the same orders as the member's purchased books (`order_item` self-join on `order_id`), counted per candidate; this is what `order_item(product_id, order_id)` indexes.
4. *Fallback:* guests, new members or too few results are filled from `product_collection` type `RECOMMENDED`, then `BESTSELLER`.
5. For the Cart screen, the same scoring is seeded with the books currently in the cart plus history; `product_relation` `CROSS_SELL`/`UP_SELL` rows of cart items rank first.

**Bestsellers / New Launches:** read from `product_collection` (curated, refreshable by a scheduled job or admin); fallback is `copies_sold desc` and `published_on desc`.

**Related Reads (product detail):** `product_relation` rows of type `RELATED`; if fewer than N, fill with books of the same author, then same category.

**Buy It Again (My Orders):**
- `GET /orders/buy-again` returns distinct books from the member's eligible orders, most recently bought first (`MAX(placed_at)`, `SUM(quantity)` as purchase count), limited to currently active, entitled books. Out-of-stock books are returned flagged as unavailable.
- Each order card also has a Buy It Again button: `POST /cart/items/from-order/{orderId}` adds every still-available item to the cart at the **current** price (not the old `unit_price`), merging quantities with existing cart lines (cap 99) and returning a list of skipped items so the UI can tell the user.

---

## 5. Open points for review

| # | Point | Current assumption |
|---|---|---|
| 1 | Totals differ between designs: cart shows ₹470, payment screen shows ₹580. | **Decided:** both are placeholders. The backend computes `subtotal + tax + delivery(0) − coupon`; the same `orders.total_amount` is shown on cart, checkout and payment. |
| 2 | "Sells 145 copies sold" label wording on product detail. | Shown as "145 copies sold" from `product.copies_sold`. |
| 3 | Tax model. | **Decided:** standard flat tax on all books, prices exclusive of tax, tax computed on (subtotal − discount). Seeded as one `store.tax_rate_pct` = 18.00 (assumed value for "standard tax"; change the seed value if another rate is wanted). |
| 4 | Discount. | **Decided:** flat ₹100 off. Implemented as one seeded coupon `FLAT100` (`FIXED`, 100.00, `min_order_amount` 0), entered through the existing Apply Coupon field. The discount can never exceed the subtotal. |
| 5 | Delivery charge. | **Decided:** shipping is free for all; `delivery_charge` and `shipping_charge` are always 0. `shipment_rate` is kept only to give `eta_days` for "Delivery by". |
| 6 | Gift points. | **Decided:** no earned points and no gift points. The gift-point ledger, redemption toggle and related API/columns are removed. |
| 6a | eBooks: shipment? | eBooks need no shipping; open whether an order of only eBooks skips `shipment`. Assumed to follow the same flow for now (mock). |
| 7 | Partial returns / cancellations. | Cancel is whole-order; returns are per item through `return_request`. Order moves to `RETURNED` when all requested returns are received. |
| 8 | Wallet top-up and gift flows. | Modelled as `wallet_txn` types `TOP_UP`/`GIFT`; no sender/recipient model for gifts and no screen. |
| 9 | Guest checkout: guest has no email/password. | Guest uses the checkout address email; a guest cannot use wallet or wishlist, and cannot see order history after the token expires. |
| 10 | Entitlement semantics. | Catalog visible if it has no entitlement rows or the member's roles share one entitlement with it. |
| 11 | Stock handling. | `stock_qty` decremented on `CONFIRMED`, restored on cancel/return; no reservation during `PENDING_PAYMENT`. |
| 12 | Payment gateway card data. | Mock gateway receives card data in memory only; real PCI scope is out of scope for this demo. |
