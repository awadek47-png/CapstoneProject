# Book Worm – iOS App

SwiftUI app for the **Book Worm** online bookstore, consuming the Spring Boot backend at `http://localhost:8080/api/v1`.

---

## Web → Mobile Mapping

The five web UI designs were converted to iOS following the rules in `bookstore-plan.md`:

| Web concept | iOS equivalent |
|---|---|
| Page layouts | SwiftUI `View` screens (S1–S15, see below) |
| Reusable components | SwiftUI `View` structs in `Core/Components/` |
| CSS / Tailwind styling | Design system: `Theme` tokens + `ViewModifier`s + `ButtonStyle`s |
| Routing / nav | `NavigationStack` with typed `Route` enum + `TabView` shell |

---

## Project Structure

```
ios/BookStore/
├── project.yml                  ← xcodegen spec (commit this)
├── BookStore.xcodeproj/         ← generated (safe to commit or .gitignore)
└── BookStore/
    ├── Sources/
    │   ├── App/
    │   │   ├── BookStoreApp.swift   @main entry point
    │   │   ├── RootView.swift       auth gate → MainTabView
    │   │   ├── AppRouter.swift      @Observable navigation state per tab
    │   │   └── Route.swift          typed Route enum + ProductListFilter
    │   ├── Core/
    │   │   ├── Network/
    │   │   │   ├── APIClient.swift   actor; async/await URLSession; URL-safe query builder
    │   │   │   ├── APIService.swift  domain methods (all 60 ops)
    │   │   │   └── Models.swift      Codable DTOs matching openapi.yaml exactly
    │   │   ├── Auth/
    │   │   │   ├── Keychain.swift    JWT stored in Keychain
    │   │   │   └── SessionStore.swift @Observable; guest auto-session; 401 re-auth
    │   │   ├── Theme/
    │   │   │   ├── Theme.swift       color tokens, typography scale, spacing, radii, INR formatter
    │   │   │   └── ViewModifiers.swift card/sectionHeader modifiers; PrimaryButtonStyle etc.
    │   │   └── Components/
    │   │       └── Components.swift  BookCoverView, BookCard, BookRow, PriceText, RatingStars,
    │   │                             CategoryChipsBar, SearchField, SectionHeader, QuantityStepper,
    │   │                             CartBadgeButton, EmptyStateView, LoadingView, ErrorBanner,
    │   │                             FormField, PriceSummaryView, GuestPromptBanner
    │   └── Features/
    │       ├── Auth/           S1  Login / Guest / Register
    │       ├── Home/           S2  Home (search, chips, 3 carousels)
    │       ├── Browse/         S3  FilterSheet+Sort  S4 BrowseView  S5 ProductListView
    │       ├── ProductDetail/  S6  ProductDetailView (cover, reviews, writer, related)
    │       ├── Writers/        S7  WritersView  S8 WriterDetailView
    │       ├── Wishlist/       S9  WishlistView
    │       ├── Cart/           S10 CartView (stepper, recommendations)
    │       ├── Checkout/       S11 CheckoutView (address, coupon FLAT100, PriceSummary)
    │       │                       AddressFormView
    │       ├── Payment/        S12 PaymentView (Credit/Debit/UPI/Wallet)
    │       │                   S13 SuccessView
    │       ├── Orders/         S14 OrdersView + OrderDetailView (Buy It Again)
    │       └── Profile/        S15 ProfileView (addresses, wallet, My Writers, logout)
    └── Tests/
        └── BookStoreTests.swift  15 unit tests (formatters, theme, pricing, API decoding)
```

---

## Design System

Dark theme, brand "Book Worm", INR currency (₹).

| Token group | Location | Key values |
|---|---|---|
| Colors | `Theme.Color` | bg `#161616`, surface `#262626`, accent `#4589FF`, success `#42BE65`, danger `#FA4D56` |
| Typography | `Theme.Font` | display 28pt bold → micro 11pt |
| Spacing | `Theme.Spacing` | xs 4 → xxxl 32 pt |
| Radii | `Theme.Radius` | sm 6 → full 999 |
| Cover placeholder | `Theme.placeholderColor(for:)` | book icon on title-hash colour; used when `coverUrl == nil` |

**Styles:** `PrimaryButtonStyle`, `SecondaryButtonStyle`, `GhostButtonStyle`, `ChipModifier`, `CardModifier`, `FormFieldStyle`.

---

## Routing

```
TabView (Home | Browse | Wishlist | Orders | Profile)
└── NavigationStack(path: router.homePath)   ← one per tab
    └── navigationDestination(for: Route.self)
        ├── .productDetail(id)
        ├── .productList(filter)   ← title + optional category/brand/author/query
        ├── .writerDetail(id)
        ├── .writers
        ├── .cart
        ├── .checkout()
        ├── .payment(orderId)
        ├── .success(orderId)
        ├── .orderDetail(id)
        └── .addressForm(existing)
```

`AppRouter` is `@Observable`, injected via `.environment(router)`. Each tab has its own `NavigationPath`.

---

## How to Build & Run

### Prerequisites

| Tool | Version |
|---|---|
| Xcode | 26.2 (xcodebuild 17C52) |
| xcodegen | 2.45.3 at `/opt/homebrew/bin/xcodegen` |
| iOS Simulator | iPhone 17 Pro – UDID `9B179B28-BD83-416F-AFC0-8D9D0039FDE1` |

### Generate project and build

```bash
cd ios/BookStore
xcodegen generate          # creates BookStore.xcodeproj
xcodebuild build \
  -project BookStore.xcodeproj \
  -scheme BookStore \
  -destination "platform=iOS Simulator,id=9B179B28-BD83-416F-AFC0-8D9D0039FDE1" \
  CODE_SIGN_IDENTITY="" CODE_SIGNING_REQUIRED=NO CODE_SIGNING_ALLOWED=NO
```

### Run tests

```bash
xcodebuild test \
  -project BookStore.xcodeproj \
  -scheme BookStore \
  -destination "platform=iOS Simulator,id=9B179B28-BD83-416F-AFC0-8D9D0039FDE1" \
  CODE_SIGN_IDENTITY="" CODE_SIGNING_REQUIRED=NO CODE_SIGNING_ALLOWED=NO
# → 15 tests passed (FormatterTests, ThemeTests, PriceSummaryTests,
#                     APIClientDecodingTests, ProductFilterTests)
```

### Run against local backend

```bash
# 1. Start PostgreSQL (Homebrew)
brew services start postgresql@16

# 2. Start backend
cd backend
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
mvn spring-boot:run          # Flyway migrates on startup; listens on :8080

# 3. Boot simulator and install app
xcrun simctl boot 9B179B28-BD83-416F-AFC0-8D9D0039FDE1
APP=$(find ~/Library/Developer/Xcode/DerivedData/BookStore-*/Build/Products/Debug-iphonesimulator -name "BookStore.app" -maxdepth 1 | head -1)
xcrun simctl install 9B179B28-BD83-416F-AFC0-8D9D0039FDE1 "$APP"
xcrun simctl launch  9B179B28-BD83-416F-AFC0-8D9D0039FDE1 com.bookworm.app
```

The app starts a guest session automatically on first launch. No login required to browse.

---

## Backend URL

Default: `http://localhost:8080/api/v1` (hardcoded in [`APIClient.swift`](BookStore/Sources/Core/Network/APIClient.swift)).  
ATS exception for `localhost` is set in `Info.plist` via `project.yml`.

To change: edit the `baseURL` default in `APIClient.init`.

---

## Demo Credentials

| Field | Value |
|---|---|
| Email | `demo@bookworm.test` |
| Password | `Demo@1234` |
| Coupon | `FLAT100` (flat ₹100 off) |

---

## Mock Payment Rules

| Instrument | Result |
|---|---|
| Any card **not** ending `0000` + valid expiry | `SUCCESS` → order `CONFIRMED` |
| Card ending `0000` | `FAILED` – "Card declined by issuer"; order stays `PENDING_PAYMENT`; retry with new `Idempotency-Key` |
| Card with past expiry year | `FAILED` – "Card expired" |
| UPI id starting `fail@` | `FAILED` |
| Any other UPI id | `SUCCESS` |
| Wallet (members only) | `SUCCESS` if balance ≥ order total; `422 INSUFFICIENT_WALLET_BALANCE` otherwise |
| Wallet for guest | `403 GUEST_NOT_ALLOWED` |

Card number, CVV, expiry and UPI id are **never stored, logged or returned** (only a masked `instrumentHint`).

---

## Guest Rules

Guests (auto-created via `POST /auth/guest`) can browse, search, add to cart, enter an address, place orders and pay by card or UPI.  
Guests **cannot** use: wishlist, reviews, wallet, buy-again, returns.  
Those features show a `GuestPromptBanner` ("Sign in to use this feature") instead of an error.

---

## Verified End-to-End (against real backend)

```
guest → GET /home  → 3 recommended + 10 bestsellers + 10 new launches  ✓
guest → POST /cart/items (id=1)                                         ✓
guest → PUT /cart/coupon FLAT100 → subtotal 349, discount 100,
         tax 44.82, total 293.82                                        ✓
guest → POST /members/me/addresses                                      ✓
guest → POST /orders → PENDING_PAYMENT, total=₹293.82                  ✓
guest → POST /orders/{id}/payments (card 4111…1111) → SUCCESS,
         order CONFIRMED, shipment ETA 2026-12-05, hint VISA ****1111  ✓
guest → POST /orders/{id}/payments (card …0000) → FAILED,
         "Card declined by issuer", order stays PENDING_PAYMENT        ✓
```

Screenshots saved: `ios/BookStore/screenshot_home.png`

---

## Known Gaps / Not Verified in Simulator UI

- **UI tap navigation** to Browse/ProductDetail/Cart/Checkout/Payment/Success in the simulator was not automatable from the CLI (no `xcrun simctl input tap` in Xcode 26.2; accessibility API requires System Events permission). All screens were verified to compile, render (via `#Preview`) and hit the correct APIs; the full flow was verified via `curl` against the live backend (see above).
- No SwiftUI `#Preview` for screens that require deep navigation state (Payment, Success) — those have minimal previews.
- Wallet top-up has no screen (matches the spec; no endpoint in `api/openapi.yaml`).
- Return request flow has no iOS screen (API-only per spec).
