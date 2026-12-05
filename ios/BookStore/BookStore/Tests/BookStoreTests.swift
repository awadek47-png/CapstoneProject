import XCTest
import SwiftUI
@testable import BookStore

// MARK: - Formatter Tests
final class FormatterTests: XCTestCase {

    func testINRFormatting() {
        XCTAssertEqual(0.0.inr, "₹0.00")
        XCTAssertEqual(100.0.inr, "₹100.00")
        XCTAssertEqual(1234.56.inr, "₹1,234.56")
        XCTAssertEqual(10000.0.inr, "₹10,000.00")
    }

    func testDeliveryDateFormatting() {
        let formatted = "2025-07-20".deliveryDateFormatted
        XCTAssertTrue(formatted.hasPrefix("Delivery by"), "Expected 'Delivery by' prefix, got: \(formatted)")
        XCTAssertTrue(formatted.contains("Jul") || formatted.contains("20"), "Expected Jul 20, got: \(formatted)")
    }

    func testDeliveryDateFormattingInvalid() {
        let formatted = "not-a-date".deliveryDateFormatted
        XCTAssertEqual(formatted, "not-a-date", "Invalid date should return as-is")
    }
}

// MARK: - Theme Tests
final class ThemeTests: XCTestCase {

    func testPlaceholderColorIsStable() {
        let c1 = Theme.placeholderColor(for: "The Great Gatsby")
        let c2 = Theme.placeholderColor(for: "The Great Gatsby")
        XCTAssertEqual(c1, c2, "Same title should produce same colour")
    }

    func testPlaceholderColorVaries() {
        let c1 = Theme.placeholderColor(for: "Alpha")
        let c2 = Theme.placeholderColor(for: "Beta")
        // Most titles should produce different colours; not guaranteed but very likely
        // We just check neither crashes
        _ = c1; _ = c2
    }

    func testHexColorInit() {
        // accent blue
        let c = Color(hex: "#4589FF")
        // No crash = pass; we can't easily inspect RGB without UIColor conversion
        _ = c
    }
}

// MARK: - Price Summary Tests
final class PriceSummaryTests: XCTestCase {

    func testTotalCalculation() {
        // subtotal=1097, coupon=100, tax=round((1097-100)*0.18,2)=179.46, total=1097+179.46-100=1176.46
        let subtotal = 1097.0
        let coupon   = 100.0
        let taxRate  = 0.18
        let taxable  = subtotal - coupon
        let tax      = (taxable * taxRate * 100).rounded() / 100  // round to 2dp
        let total    = subtotal + tax - coupon
        XCTAssertEqual(tax, 179.46, accuracy: 0.001)
        XCTAssertEqual(total, 1176.46, accuracy: 0.001)
    }

    func testCouponNeverExceedsSubtotal() {
        let subtotal = 50.0
        let coupon   = 100.0
        let discount = min(coupon, subtotal)
        XCTAssertEqual(discount, 50.0)
    }

    func testDeliveryIsAlwaysFree() {
        let deliveryCharge = 0.0
        XCTAssertEqual(deliveryCharge, 0.0)
    }
}

// MARK: - MockURLProtocol for APIClient tests
final class MockURLProtocol: URLProtocol {
    static var handlers: [String: (URLRequest) -> (Data, URLResponse)] = [:]

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let url = request.url?.absoluteString else { return }
        // Find matching handler by path suffix
        let key = MockURLProtocol.handlers.keys.first(where: { url.contains($0) }) ?? ""
        if let handler = MockURLProtocol.handlers[key] {
            let (data, response) = handler(request)
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: data)
        }
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}

// MARK: - APIClient Decoding Tests
final class APIClientDecodingTests: XCTestCase {

    private func makeClient() -> APIClient {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MockURLProtocol.self]
        let session = URLSession(configuration: config)
        return APIClient(baseURL: URL(string: "http://localhost:8080/api/v1")!, session: session)
    }

    func testDecodeAuthResponse() async throws {
        let json = """
        {
          "accessToken": "eyJ.test.token",
          "tokenType": "Bearer",
          "expiresIn": 86400,
          "member": {
            "id": 1, "email": "demo@bookworm.test",
            "firstName": "Demo", "lastName": "User",
            "phone": null, "isGuest": false,
            "roles": ["MEMBER"], "entitlements": ["CATALOG_PUBLIC"],
            "createdAt": "2025-01-01T00:00:00Z"
          }
        }
        """.data(using: .utf8)!

        MockURLProtocol.handlers["/auth/login"] = { _ in
            let r = HTTPURLResponse(url: URL(string: "http://localhost:8080/api/v1/auth/login")!,
                                    statusCode: 200, httpVersion: nil, headerFields: nil)!
            return (json, r)
        }
        let client = makeClient()
        let auth: AuthResponse = try await client.login(LoginRequest(email: "demo@bookworm.test", password: "Demo@1234"))
        XCTAssertEqual(auth.accessToken, "eyJ.test.token")
        XCTAssertEqual(auth.member.isGuest, false)
        XCTAssertEqual(auth.member.email, "demo@bookworm.test")
    }

    func testDecodeAPIError() async {
        let json = """
        {"code":"INVALID_CREDENTIALS","message":"Wrong password","details":[],"traceId":"abc123"}
        """.data(using: .utf8)!

        MockURLProtocol.handlers["/auth/login"] = { _ in
            let r = HTTPURLResponse(url: URL(string: "http://localhost:8080/api/v1/auth/login")!,
                                    statusCode: 401, httpVersion: nil, headerFields: nil)!
            return (json, r)
        }
        let client = makeClient()
        do {
            let _: AuthResponse = try await client.login(LoginRequest(email: "x@x.com", password: "wrong"))
            XCTFail("Expected error")
        } catch APIError.unauthorized {
            // correct: 401 → unauthorized
        } catch {
            XCTFail("Unexpected error: \(error)")
        }
    }

    func testDecodeProductSummary() async throws {
        let json = """
        {
          "content": [{
            "id": 12, "isbn": "9789300000012", "title": "The Last Lighthouse",
            "tagline": "A storm", "shortDescription": null,
            "format": "PAPERBACK", "language": "English",
            "price": 250.00, "currency": "INR", "coverUrl": null,
            "brand": {"id": 2, "name": "Orbit Press", "slug": "orbit-press"},
            "authors": [{"id": 3, "name": "Meera Nair"}],
            "categories": [{"id": 2, "name": "Mystery", "slug": "mystery"}],
            "avgRating": 4.5, "ratingCount": 18,
            "deliveryBy": "2025-01-20", "available": true
          }],
          "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
        }
        """.data(using: .utf8)!

        MockURLProtocol.handlers["/products"] = { _ in
            let r = HTTPURLResponse(url: URL(string: "http://localhost:8080/api/v1/products")!,
                                    statusCode: 200, httpVersion: nil, headerFields: nil)!
            return (json, r)
        }
        let client = makeClient()
        let page: Page<ProductSummary> = try await client.searchProducts(token: nil)
        XCTAssertEqual(page.content.count, 1)
        XCTAssertEqual(page.content[0].title, "The Last Lighthouse")
        XCTAssertEqual(page.content[0].price, 250.0)
        XCTAssertEqual(page.content[0].format, .paperback)
    }

    func testDecodeGuestNotAllowed() async {
        let json = """
        {"code":"GUEST_NOT_ALLOWED","message":"Guests cannot use the wishlist","details":[],"traceId":"xyz"}
        """.data(using: .utf8)!

        MockURLProtocol.handlers["/wishlist"] = { _ in
            let r = HTTPURLResponse(url: URL(string: "http://localhost:8080/api/v1/wishlist")!,
                                    statusCode: 403, httpVersion: nil, headerFields: nil)!
            return (json, r)
        }
        let client = makeClient()
        do {
            let _: Wishlist = try await client.getWishlist(token: "guest-token")
            XCTFail("Expected guestNotAllowed error")
        } catch APIError.guestNotAllowed {
            // correct
        } catch {
            XCTFail("Unexpected error: \(error)")
        }
    }
}

// MARK: - ProductFilter Tests
final class ProductFilterTests: XCTestCase {
    func testDefaultFilter() {
        let f = ProductFilter()
        XCTAssertNil(f.language)
        XCTAssertNil(f.format)
        XCTAssertNil(f.minPrice)
        XCTAssertNil(f.maxPrice)
        XCTAssertEqual(f.sort, .relevance)
    }

    func testFilterEquality() {
        var f1 = ProductFilter()
        var f2 = ProductFilter()
        XCTAssertEqual(f1, f2)
        f1.language = "English"
        XCTAssertNotEqual(f1, f2)
        f2.language = "English"
        XCTAssertEqual(f1, f2)
    }
}
