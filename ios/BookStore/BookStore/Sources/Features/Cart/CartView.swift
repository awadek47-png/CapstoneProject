import SwiftUI
import Observation

// MARK: - S10 CartViewModel
@Observable
final class CartViewModel {
    var cart: Cart? = nil
    var recommendations: [ProductSummary] = []
    var isLoading = false
    var errorMsg: String? = nil
    var updatingItemId: Int? = nil

    @MainActor
    func load(token: String) async {
        isLoading = true
        errorMsg = nil
        do {
            cart = try await APIClient.shared.getCart(token: token)
            recommendations = (try? await APIClient.shared.getCartRecommendations(token: token)) ?? []
        } catch let e as APIError { errorMsg = e.errorDescription
        } catch { errorMsg = error.localizedDescription }
        isLoading = false
    }

    @MainActor
    func updateQty(itemId: Int, qty: Int, token: String) async {
        updatingItemId = itemId
        do {
            cart = try await APIClient.shared.updateCartItem(itemId: itemId, quantity: qty, token: token)
        } catch {}
        updatingItemId = nil
    }

    @MainActor
    func removeItem(itemId: Int, token: String) async {
        do { cart = try await APIClient.shared.removeCartItem(itemId: itemId, token: token) }
        catch {}
    }

    @MainActor
    func addFromCatalog(productId: Int, token: String) async {
        do { cart = try await APIClient.shared.addCartItem(CartItemAddRequest(productId: productId, quantity: 1), token: token) }
        catch {}
    }
}

// MARK: - S10 CartView
struct CartView: View {
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = CartViewModel()
    @Binding var cartCount: Int

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if vm.isLoading && vm.cart == nil {
                LoadingView()
            } else if let cart = vm.cart {
                if cart.items.isEmpty {
                    EmptyStateView(icon: "cart", title: "Your cart is empty",
                                   message: "Browse books and add them here.",
                                   buttonTitle: "Browse Books") {
                        router.selectedTab = .browse
                    }
                } else {
                    cartContent(cart)
                }
            }
        }
        .navigationTitle("My Cart")
        .navigationBarTitleDisplayMode(.large)
        .task { await load() }
        .refreshable { await load() }
        .onChange(of: vm.cart?.itemCount) { _, c in cartCount = c ?? 0 }
    }

    private func cartContent(_ cart: Cart) -> some View {
        ScrollView {
            VStack(spacing: Theme.Spacing.lg) {
                if let err = vm.errorMsg {
                    ErrorBanner(message: err) { Task { await load() } }
                }

                // Cart items
                ForEach(cart.items) { item in
                    cartItemRow(item)
                }

                // Coupon info
                if let code = cart.couponCode {
                    HStack {
                        Image(systemName: "tag.fill").foregroundStyle(Theme.Color.success)
                        Text("Coupon \(code) applied").font(Theme.Font.captionMed).foregroundStyle(Theme.Color.success)
                        Spacer()
                    }
                    .padding(Theme.Spacing.md)
                    .cardStyle()
                    .padding(.horizontal, Theme.Spacing.lg)
                }

                // Proceed button
                Button("Proceed to Checkout") {
                    router.push(.checkout())
                }
                .buttonStyle(PrimaryButtonStyle())
                .padding(.horizontal, Theme.Spacing.lg)

                // Recommendations
                if !vm.recommendations.isEmpty {
                    VStack(alignment: .leading, spacing: Theme.Spacing.md) {
                        SectionHeader(title: "You May Also Like")
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: Theme.Spacing.md) {
                                ForEach(vm.recommendations) { book in
                                    BookCard(book: book) {
                                        router.push(.productDetail(id: book.id))
                                    }
                                }
                            }
                            .padding(.horizontal, Theme.Spacing.lg)
                        }
                    }
                }

                Spacer(minLength: Theme.Spacing.xxxl)
            }
            .padding(.top, Theme.Spacing.md)
        }
    }

    private func cartItemRow(_ item: CartItem) -> some View {
        HStack(alignment: .top, spacing: Theme.Spacing.md) {
            BookCoverView(title: item.product.title, coverUrl: item.product.coverUrl,
                         width: 60, height: 80)

            VStack(alignment: .leading, spacing: Theme.Spacing.xs) {
                Text(item.product.title)
                    .font(Theme.Font.bodyMed).foregroundStyle(Theme.Color.text).lineLimit(2)
                PriceText(price: item.unitPrice)
                Text(item.product.deliveryBy.deliveryDateFormatted)
                    .font(Theme.Font.micro).foregroundStyle(Theme.Color.success)

                HStack {
                    QuantityStepper(
                        quantity: Binding(
                            get: { item.quantity },
                            set: { qty in
                                guard let t = session.token else { return }
                                Task { await vm.updateQty(itemId: item.id, qty: qty, token: t) }
                            }
                        )
                    )
                    Spacer()
                    Button { guard let t = session.token else { return }
                        Task { await vm.removeItem(itemId: item.id, token: t) }
                    } label: {
                        Image(systemName: "trash").foregroundStyle(Theme.Color.danger)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(Theme.Spacing.md)
        .cardStyle()
        .padding(.horizontal, Theme.Spacing.lg)
        .opacity(vm.updatingItemId == item.id ? 0.5 : 1)
    }

    private func load() async {
        guard let t = session.token else { return }
        await vm.load(token: t)
    }
}
