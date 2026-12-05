import Foundation

// MARK: - Domain-scoped API service methods, all using APIClient
// Grouped by OpenAPI tag. All methods are async throws and pass the token.

extension APIClient {

    // ---------------------------------------------------------------- Auth
    func guestSession() async throws -> AuthResponse {
        try await request("/auth/guest", method: "POST")
    }
    func login(_ req: LoginRequest) async throws -> AuthResponse {
        try await request("/auth/login", method: "POST", body: req)
    }
    func register(_ req: RegisterRequest) async throws -> AuthResponse {
        try await request("/auth/register", method: "POST", body: req)
    }
    func logout(token: String) async throws {
        try await requestVoid("/auth/logout", method: "POST", token: token)
    }

    // ---------------------------------------------------------------- Member
    func myProfile(token: String) async throws -> MemberProfile {
        try await request("/members/me", token: token)
    }
    func updateProfile(_ req: ProfileUpdateRequest, token: String) async throws -> MemberProfile {
        try await request("/members/me", method: "PUT", body: req, token: token)
    }
    func listAddresses(token: String) async throws -> [Address] {
        try await request("/members/me/addresses", token: token)
    }
    func createAddress(_ req: AddressRequest, token: String) async throws -> Address {
        try await request("/members/me/addresses", method: "POST", body: req, token: token)
    }
    func updateAddress(_ req: AddressRequest, id: Int, token: String) async throws -> Address {
        try await request("/members/me/addresses/\(id)", method: "PUT", body: req, token: token)
    }
    func deleteAddress(id: Int, token: String) async throws {
        try await requestVoid("/members/me/addresses/\(id)", method: "DELETE", token: token)
    }
    func getWishlist(token: String) async throws -> Wishlist {
        try await request("/wishlist", token: token)
    }
    func addWishlistItem(productId: Int, token: String) async throws {
        try await requestVoid("/wishlist/items/\(productId)", method: "PUT", token: token)
    }
    func removeWishlistItem(productId: Int, token: String) async throws {
        try await requestVoid("/wishlist/items/\(productId)", method: "DELETE", token: token)
    }

    // ---------------------------------------------------------------- Catalog
    func listCategories() async throws -> [Category] {
        try await request("/categories")
    }
    func listBrands() async throws -> [Brand] {
        try await request("/brands")
    }
    func listAuthors(q: String? = nil, page: Int = 0, size: Int = 20) async throws -> Page<Author> {
        let p = url("/authors", query: ["q": q, "page": "\(page)", "size": "\(size)"])
        return try await request(p)
    }
    func getAuthor(id: Int, token: String? = nil) async throws -> AuthorDetail {
        try await request("/authors/\(id)", token: token)
    }
    func searchProducts(q: String? = nil, category: Int? = nil, brand: Int? = nil,
                        author: Int? = nil, language: String? = nil, format: String? = nil,
                        minPrice: Double? = nil, maxPrice: Double? = nil,
                        sort: String? = nil, page: Int = 0, size: Int = 20,
                        token: String? = nil) async throws -> Page<ProductSummary> {
        let p = url("/products", query: [
            "q": q, "category": category.map(String.init), "brand": brand.map(String.init),
            "author": author.map(String.init), "language": language, "format": format,
            "minPrice": minPrice.map { "\($0)" }, "maxPrice": maxPrice.map { "\($0)" },
            "sort": sort, "page": "\(page)", "size": "\(size)"
        ])
        return try await request(p, token: token)
    }
    func getProduct(id: Int, token: String? = nil) async throws -> ProductDetail {
        try await request("/products/\(id)", token: token)
    }
    func getRelatedProducts(productId: Int, type: String = "RELATED", limit: Int = 10, token: String? = nil) async throws -> [ProductSummary] {
        let p = url("/products/\(productId)/related", query: ["type": type, "limit": "\(limit)"])
        return try await request(p, token: token)
    }
    func listReviews(productId: Int, page: Int = 0, size: Int = 20) async throws -> Page<Review> {
        try await request(url("/products/\(productId)/reviews", query: ["page": "\(page)", "size": "\(size)"]))
    }
    func createReview(productId: Int, req: ReviewCreateRequest, token: String) async throws -> Review {
        try await request("/products/\(productId)/reviews", method: "POST", body: req, token: token)
    }
    func getHome(limit: Int = 10, token: String? = nil) async throws -> HomeSections {
        try await request(url("/home", query: ["limit": "\(limit)"]), token: token)
    }

    // ---------------------------------------------------------------- Cart
    func getCart(token: String) async throws -> Cart {
        try await request("/cart", token: token)
    }
    func addCartItem(_ req: CartItemAddRequest, token: String) async throws -> Cart {
        try await request("/cart/items", method: "POST", body: req, token: token)
    }
    func updateCartItem(itemId: Int, quantity: Int, token: String) async throws -> Cart {
        try await request("/cart/items/\(itemId)", method: "PATCH", body: CartItemUpdateRequest(quantity: quantity), token: token)
    }
    func removeCartItem(itemId: Int, token: String) async throws -> Cart {
        try await request("/cart/items/\(itemId)", method: "DELETE", token: token)
    }
    func addItemsFromOrder(orderId: Int, token: String) async throws -> AddFromOrderResult {
        try await request("/cart/items/from-order/\(orderId)", method: "POST", token: token)
    }
    func applyCoupon(code: String, token: String) async throws -> CartSummary {
        try await request("/cart/coupon", method: "PUT", body: ApplyCouponRequest(code: code), token: token)
    }
    func removeCoupon(token: String) async throws -> CartSummary {
        try await request("/cart/coupon", method: "DELETE", token: token)
    }
    func getCartSummary(addressId: Int? = nil, token: String) async throws -> CartSummary {
        let p = url("/cart/summary", query: ["addressId": addressId.map(String.init)])
        return try await request(p, token: token)
    }
    func getCartRecommendations(limit: Int = 10, token: String) async throws -> [ProductSummary] {
        try await request(url("/cart/recommendations", query: ["limit": "\(limit)"]), token: token)
    }

    // ---------------------------------------------------------------- Order
    func createOrder(addressId: Int, token: String) async throws -> Order {
        try await request("/orders", method: "POST", body: CreateOrderRequest(addressId: addressId), token: token)
    }
    func listOrders(page: Int = 0, size: Int = 20, token: String) async throws -> Page<OrderSummary> {
        try await request(url("/orders", query: ["page": "\(page)", "size": "\(size)"]), token: token)
    }
    func getOrder(id: Int, token: String) async throws -> Order {
        try await request("/orders/\(id)", token: token)
    }
    func cancelOrder(id: Int, reason: String? = nil, token: String) async throws -> Order {
        try await request("/orders/\(id)/cancel", method: "POST", body: CancelOrderRequest(reason: reason), token: token)
    }
    func listBuyAgain(page: Int = 0, size: Int = 20, token: String) async throws -> Page<BuyAgainItem> {
        try await request(url("/orders/buy-again", query: ["page": "\(page)", "size": "\(size)"]), token: token)
    }
    func getOrderStatusHistory(id: Int, token: String) async throws -> [OrderStatusHistoryEntry] {
        try await request("/orders/\(id)/status-history", token: token)
    }

    // ---------------------------------------------------------------- Payment
    func payOrderCard(orderId: Int, req: CardPaymentRequest, idempotencyKey: String, token: String) async throws -> Payment {
        try await request("/orders/\(orderId)/payments", method: "POST", body: req,
                          headers: ["Idempotency-Key": idempotencyKey], token: token)
    }
    func payOrderUPI(orderId: Int, req: UpiPaymentRequest, idempotencyKey: String, token: String) async throws -> Payment {
        try await request("/orders/\(orderId)/payments", method: "POST", body: req,
                          headers: ["Idempotency-Key": idempotencyKey], token: token)
    }
    func payOrderWallet(orderId: Int, idempotencyKey: String, token: String) async throws -> Payment {
        try await request("/orders/\(orderId)/payments", method: "POST", body: WalletPaymentRequest(),
                          headers: ["Idempotency-Key": idempotencyKey], token: token)
    }
    func getWallet(token: String) async throws -> Wallet {
        try await request("/wallet", token: token)
    }
    func listWalletTransactions(page: Int = 0, size: Int = 20, token: String) async throws -> Page<WalletTransaction> {
        try await request(url("/wallet/transactions", query: ["page": "\(page)", "size": "\(size)"]), token: token)
    }
}
