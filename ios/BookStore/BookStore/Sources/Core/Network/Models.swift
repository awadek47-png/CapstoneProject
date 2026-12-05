import Foundation

// MARK: - API Error model matching {code, message, details[], traceId}
struct APIErrorResponse: Decodable {
    let code: String
    let message: String
    let details: [APIErrorDetail]
    let traceId: String?
}

struct APIErrorDetail: Decodable {
    let field: String?
    let message: String
}

enum APIError: Error, LocalizedError {
    case httpError(statusCode: Int, response: APIErrorResponse)
    case decoding(Error)
    case network(Error)
    case unauthorized
    case guestNotAllowed
    case unknown

    var errorDescription: String? {
        switch self {
        case .httpError(_, let r):  return r.message
        case .decoding(let e):      return "Decode error: \(e.localizedDescription)"
        case .network(let e):       return "Network error: \(e.localizedDescription)"
        case .unauthorized:         return "Session expired. Please log in again."
        case .guestNotAllowed:      return "Sign in to use this feature."
        case .unknown:              return "An unexpected error occurred."
        }
    }

    var isGuestNotAllowed: Bool {
        if case .guestNotAllowed = self { return true }
        if case .httpError(_, let r) = self, r.code == "GUEST_NOT_ALLOWED" { return true }
        return false
    }
}

// MARK: - Page envelope
struct Page<T: Decodable>: Decodable {
    let content: [T]
    let page: Int
    let size: Int
    let totalElements: Int
    let totalPages: Int
}

// MARK: - Enums (mirror OpenAPI)
enum OrderStatus: String, Codable { case pendingPayment = "PENDING_PAYMENT", confirmed = "CONFIRMED", shipped = "SHIPPED", delivered = "DELIVERED", cancelled = "CANCELLED", returnRequested = "RETURN_REQUESTED", returned = "RETURNED" }
enum PaymentStatus: String, Codable { case initiated = "INITIATED", success = "SUCCESS", failed = "FAILED", partiallyRefunded = "PARTIALLY_REFUNDED", refunded = "REFUNDED" }
enum PaymentMethod: String, Codable { case creditCard = "CREDIT_CARD", debitCard = "DEBIT_CARD", upi = "UPI", wallet = "WALLET"
    var displayName: String {
        switch self {
        case .creditCard: return "Credit Card"
        case .debitCard:  return "Debit Card"
        case .upi:        return "UPI"
        case .wallet:     return "Wallet"
        }
    }
}
enum ProductFormat: String, Codable { case paperback = "PAPERBACK", hardcover = "HARDCOVER", ebook = "EBOOK", audiobook = "AUDIOBOOK" }
enum ProductSort: String, Codable { case relevance = "RELEVANCE", priceAsc = "PRICE_ASC", priceDesc = "PRICE_DESC", ratingDesc = "RATING_DESC", newest = "NEWEST", bestselling = "BESTSELLING" }
enum ShipmentStatus: String, Codable { case pending = "PENDING", packed = "PACKED", shipped = "SHIPPED", outForDelivery = "OUT_FOR_DELIVERY", delivered = "DELIVERED", cancelled = "CANCELLED" }
enum SkippedReason: String, Codable { case unavailable = "UNAVAILABLE", outOfStock = "OUT_OF_STOCK", notEntitled = "NOT_ENTITLED" }

// MARK: - Auth DTOs
struct RegisterRequest: Encodable {
    let email, password, firstName, lastName: String
    let phone: String?
}
struct LoginRequest: Encodable {
    let email, password: String
}
struct AuthResponse: Decodable {
    let accessToken: String
    let tokenType: String
    let expiresIn: Int
    let member: MemberProfile
}
struct MemberProfile: Decodable, Identifiable {
    let id: Int
    let email: String?
    let firstName: String?
    let lastName: String?
    let phone: String?
    let isGuest: Bool
    let roles: [String]
    let entitlements: [String]
    let createdAt: String?
    var displayName: String {
        if let f = firstName, let l = lastName { return "\(f) \(l)" }
        if let f = firstName { return f }
        return isGuest ? "Guest" : "Member"
    }
}
struct ProfileUpdateRequest: Encodable {
    let firstName, lastName: String
    let phone: String?
}

// MARK: - Address DTOs
struct AddressRequest: Encodable {
    var firstName, lastName, line1: String
    var line2: String?
    var city, state, country, postalCode, phone: String
    var phoneCountryCode: String = "+91"
    var email: String?
    var isDefault: Bool = false
}
struct Address: Decodable, Identifiable {
    let id: Int
    let firstName, lastName, line1: String
    let line2: String?
    let city, state, country, postalCode, phone: String
    let phoneCountryCode: String
    let email: String?
    let isDefault: Bool
    var displaySummary: String { "\(line1), \(city), \(state) \(postalCode)" }
    var fullName: String { "\(firstName) \(lastName)" }
}

// MARK: - Catalog DTOs
struct Category: Decodable, Identifiable { let id: Int; let parentId: Int?; let name, slug: String; let sortOrder: Int }
struct Brand: Decodable, Identifiable { let id: Int; let name, slug: String }
struct AuthorRef: Decodable, Identifiable { let id: Int; let name: String }
struct CategoryRef: Decodable, Identifiable { let id: Int; let name, slug: String }
struct Author: Decodable, Identifiable { let id: Int; let name: String; let bio: String?; let photoUrl: String? }
struct AuthorDetail: Decodable, Identifiable {
    let id: Int; let name: String; let bio: String?; let photoUrl: String?
    let books: [ProductSummary]
}

struct ProductSummary: Decodable, Identifiable {
    let id: Int
    let isbn: String?
    let title: String
    let tagline: String?
    let shortDescription: String?
    let format: ProductFormat
    let language: String
    let price: Double
    let currency: String
    let coverUrl: String?
    let brand: Brand
    let authors: [AuthorRef]
    let categories: [CategoryRef]
    let avgRating: Double
    let ratingCount: Int
    let deliveryBy: String
    let available: Bool
}

struct ProductDetail: Decodable, Identifiable {
    let id: Int
    let isbn: String?
    let title: String
    let tagline: String?
    let shortDescription: String?
    let description: String?
    let format: ProductFormat
    let language: String
    let price: Double
    let currency: String
    let coverUrl: String?
    let backCoverUrl: String?
    let brand: Brand
    let authors: [AuthorRef]
    let categories: [CategoryRef]
    let avgRating: Double
    let ratingCount: Int
    let copiesSold: Int?
    let publishedOn: String?
    let deliveryBy: String
    let available: Bool
    let inWishlist: Bool?
}

struct HomeSections: Decodable {
    let recommended: [ProductSummary]
    let bestsellers: [ProductSummary]
    let newLaunches: [ProductSummary]
}

struct Review: Decodable, Identifiable {
    let id: Int
    let productId: Int
    let authorName: String
    let rating: Int
    let comment: String
    let createdAt: String
}
struct ReviewCreateRequest: Encodable { let rating: Int; let comment: String }

// MARK: - Cart DTOs
struct CartItem: Decodable, Identifiable {
    let id: Int; let product: ProductSummary; let quantity: Int; let unitPrice: Double; let lineTotal: Double
}
struct Cart: Decodable {
    let items: [CartItem]; let itemCount: Int; let couponCode: String?
}
struct CartItemAddRequest: Encodable { let productId: Int; let quantity: Int }
struct CartItemUpdateRequest: Encodable { let quantity: Int }
struct ApplyCouponRequest: Encodable { let code: String }
struct CartSummary: Decodable {
    let itemCount: Int
    let subtotal: Double
    let couponCode: String?
    let couponDiscount: Double
    let taxRatePct: Double
    let taxAmount: Double
    let deliveryCharge: Double
    let totalAmount: Double
    let currency: String
    let deliveryBy: String
}
struct SkippedItem: Decodable { let productId: Int; let productTitle: String; let reason: SkippedReason }
struct AddFromOrderResult: Decodable { let cart: Cart; let skippedItems: [SkippedItem] }

// MARK: - Order DTOs
struct CreateOrderRequest: Encodable { let addressId: Int }
struct CancelOrderRequest: Encodable { let reason: String? }
struct OrderItem: Decodable, Identifiable {
    let id: Int; let productId: Int; let productTitle: String; let quantity: Int; let unitPrice: Double; let lineTotal: Double
}
struct OrderSummary: Decodable, Identifiable {
    let id: Int; let orderNo: String; let status: OrderStatus
    let placedAt: String; let currency: String; let itemCount: Int
    let totalAmount: Double; let deliveryBy: String?; let items: [OrderItem]
}
struct Order: Decodable, Identifiable {
    let id: Int; let orderNo: String; let status: OrderStatus
    let placedAt: String; let currency: String; let itemCount: Int
    let subtotal: Double; let couponCode: String?; let couponDiscount: Double
    let taxAmount: Double; let deliveryCharge: Double; let totalAmount: Double
    let deliveryBy: String?; let items: [OrderItem]
    let shippingAddress: Address; let payment: Payment?; let shipment: Shipment?
    let cancelledAt: String?; let cancelReason: String?
}
struct OrderStatusHistoryEntry: Decodable { let fromStatus: String?; let toStatus: String; let note: String?; let createdAt: String }
struct BuyAgainItem: Decodable { let product: ProductSummary; let lastPurchasedAt: String; let purchaseCount: Int }

// MARK: - Payment DTOs
struct CardPaymentRequest: Encodable {
    let method: String; let cardNumber, nameOnCard, cvv: String
    let expiryMonth, expiryYear: Int
}
struct UpiPaymentRequest: Encodable { let method: String = "UPI"; let upiId: String }
struct WalletPaymentRequest: Encodable { let method: String = "WALLET" }
struct Payment: Decodable, Identifiable {
    let id: Int; let orderId: Int
    let method: PaymentMethod; let status: PaymentStatus
    let amount: Double; let currency: String
    let instrumentHint: String?; let gatewayRef: String?; let failureReason: String?
    let orderStatus: OrderStatus?; let createdAt: String
}
struct Wallet: Decodable { let balance: Double; let currency: String }
struct WalletTransaction: Decodable, Identifiable {
    let id: Int; let txnType: String; let amount: Double
    let balanceAfter: Double; let paymentId: Int?; let refundId: Int?; let createdAt: String
}

// MARK: - Shipping DTOs
struct Shipment: Decodable, Identifiable {
    let id: Int; let orderId: Int; let status: ShipmentStatus
    let carrier: String?; let trackingNo: String?
    let shippingCharge: Double; let estimatedDeliveryDate: String
    let shippedAt: String?; let deliveredAt: String?
}

// MARK: - Wishlist DTOs
struct WishlistItem: Decodable { let product: ProductSummary; let addedAt: String? }
struct Wishlist: Decodable { let items: [WishlistItem] }
