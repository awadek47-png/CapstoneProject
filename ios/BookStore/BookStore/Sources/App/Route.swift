import Foundation

// MARK: - Typed Route enum for NavigationStack
// Each case matches a destination that can be pushed onto the nav stack.

enum Route: Hashable {
    case productDetail(id: Int)
    case productList(filter: ProductListFilter)
    case writerDetail(id: Int)
    case writers
    case cart
    case checkout(orderId: Int? = nil)
    case payment(orderId: Int)
    case success(orderId: Int)
    case orderDetail(id: Int)
    case addressForm(existing: Address?)

    // Address conformance helpers
    static func == (lhs: Route, rhs: Route) -> Bool {
        switch (lhs, rhs) {
        case (.productDetail(let a), .productDetail(let b)): return a == b
        case (.writerDetail(let a), .writerDetail(let b)): return a == b
        case (.writers, .writers): return true
        case (.cart, .cart): return true
        case (.checkout(let a), .checkout(let b)): return a == b
        case (.payment(let a), .payment(let b)): return a == b
        case (.success(let a), .success(let b)): return a == b
        case (.orderDetail(let a), .orderDetail(let b)): return a == b
        case (.productList(let a), .productList(let b)): return a == b
        default: return false
        }
    }

    func hash(into hasher: inout Hasher) {
        switch self {
        case .productDetail(let id):  hasher.combine("pd"); hasher.combine(id)
        case .productList(let f):     hasher.combine("pl"); hasher.combine(f.id)
        case .writerDetail(let id):   hasher.combine("wd"); hasher.combine(id)
        case .writers:                hasher.combine("wr")
        case .cart:                   hasher.combine("ca")
        case .checkout(let id):       hasher.combine("ch"); hasher.combine(id)
        case .payment(let id):        hasher.combine("pa"); hasher.combine(id)
        case .success(let id):        hasher.combine("su"); hasher.combine(id)
        case .orderDetail(let id):    hasher.combine("od"); hasher.combine(id)
        case .addressForm:            hasher.combine("af")
        }
    }
}

// MARK: - ProductListFilter carries the context for a product list push
struct ProductListFilter: Hashable, Identifiable {
    var id: String { "\(categoryId ?? -1)-\(brandId ?? -1)-\(authorId ?? -1)-\(query ?? "")" }
    var title: String = "Books"
    var categoryId: Int? = nil
    var brandId: Int? = nil
    var authorId: Int? = nil
    var query: String? = nil
}
