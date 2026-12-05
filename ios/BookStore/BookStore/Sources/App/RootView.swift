import SwiftUI

// MARK: - RootView: shows auth entry until session is established, then main tabs
struct RootView: View {
    @Environment(SessionStore.self) private var session
    @State private var router = AppRouter()
    @State private var showAuthEntry = false
    @State private var cartCount = 0

    var body: some View {
        Group {
            if showAuthEntry {
                AuthEntryView(onDone: {
                    showAuthEntry = false
                })
            } else if session.token == nil {
                LoadingView(message: "Starting session…")
                    .task { await session.ensureSession() }
            } else {
                MainTabView(cartCount: $cartCount, showAuth: { showAuthEntry = true })
                    .environment(router)
            }
        }
        .background(Theme.Color.bg.ignoresSafeArea())
    }
}

// MARK: - MainTabView: TabView shell with 5 tabs + per-tab NavigationStack
struct MainTabView: View {
    @Environment(AppRouter.self) private var router
    @Environment(SessionStore.self) private var session
    @Binding var cartCount: Int
    var showAuth: () -> Void

    var body: some View {
        @Bindable var r = router
        TabView(selection: $r.selectedTab) {
            NavigationStack(path: $r.homePath) {
                HomeView(cartCount: $cartCount, showAuth: showAuth)
                    .navigationDestinations(cartCount: $cartCount, showAuth: showAuth)
            }
            .tabItem { Label("Home", systemImage: "house.fill") }
            .tag(AppRouter.Tab.home)

            NavigationStack(path: $r.browsePath) {
                BrowseView(cartCount: $cartCount, showAuth: showAuth)
                    .navigationDestinations(cartCount: $cartCount, showAuth: showAuth)
            }
            .tabItem { Label("Browse", systemImage: "square.grid.2x2.fill") }
            .tag(AppRouter.Tab.browse)

            NavigationStack(path: $r.wishPath) {
                WishlistView(showAuth: showAuth)
                    .navigationDestinations(cartCount: $cartCount, showAuth: showAuth)
            }
            .tabItem { Label("Wishlist", systemImage: "heart.fill") }
            .tag(AppRouter.Tab.wishlist)

            NavigationStack(path: $r.ordersPath) {
                OrdersView(cartCount: $cartCount)
                    .navigationDestinations(cartCount: $cartCount, showAuth: showAuth)
            }
            .tabItem { Label("Orders", systemImage: "bag.fill") }
            .tag(AppRouter.Tab.orders)

            NavigationStack(path: $r.profilePath) {
                ProfileView(showAuth: showAuth)
                    .navigationDestinations(cartCount: $cartCount, showAuth: showAuth)
            }
            .tabItem { Label("Profile", systemImage: "person.fill") }
            .tag(AppRouter.Tab.profile)
        }
        .accentColor(Theme.Color.accent)
        .tint(Theme.Color.accent)
        .background(Theme.Color.bg)
    }
}

// MARK: - Shared NavigationDestination modifier applied to all tabs
// Keeps destination logic in one place per the DRY principle.
private extension View {
    func navigationDestinations(cartCount: Binding<Int>, showAuth: @escaping () -> Void) -> some View {
        self.navigationDestination(for: Route.self) { route in
            switch route {
            case .productDetail(let id):
                ProductDetailView(productId: id, cartCount: cartCount, showAuth: showAuth)
            case .productList(let filter):
                ProductListView(filter: filter, cartCount: cartCount, showAuth: showAuth)
            case .writerDetail(let id):
                WriterDetailView(authorId: id, cartCount: cartCount, showAuth: showAuth)
            case .writers:
                WritersView(cartCount: cartCount, showAuth: showAuth)
            case .cart:
                CartView(cartCount: cartCount)
            case .checkout:
                CheckoutView(cartCount: cartCount)
            case .payment(let orderId):
                PaymentView(orderId: orderId, cartCount: cartCount)
            case .success(let orderId):
                SuccessView(orderId: orderId)
            case .orderDetail(let id):
                OrderDetailView(orderId: id, cartCount: cartCount)
            case .addressForm(let existing):
                AddressFormView(existing: existing)
            }
        }
    }
}
