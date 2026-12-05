import SwiftUI
import Observation

// MARK: - S14 OrdersViewModel
@Observable
final class OrdersViewModel {
    var orders: [OrderSummary] = []
    var buyAgain: [BuyAgainItem] = []
    var isLoading = false
    var errorMsg: String? = nil
    var buyAgainLoading = false

    @MainActor
    func load(token: String, isGuest: Bool) async {
        isLoading = true
        errorMsg = nil
        do {
            let page = try await APIClient.shared.listOrders(token: token)
            orders = page.content
            if !isGuest {
                let ba = (try? await APIClient.shared.listBuyAgain(token: token))
                buyAgain = ba?.content ?? []
            }
        } catch let e as APIError { errorMsg = e.errorDescription
        } catch { errorMsg = error.localizedDescription }
        isLoading = false
    }

    @MainActor
    func buyItAgain(orderId: Int, token: String) async -> (Cart?, [SkippedItem]) {
        buyAgainLoading = true
        defer { buyAgainLoading = false }
        do {
            let result = try await APIClient.shared.addItemsFromOrder(orderId: orderId, token: token)
            return (result.cart, result.skippedItems)
        } catch {
            return (nil, [])
        }
    }
}

// MARK: - S14 OrdersView
struct OrdersView: View {
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = OrdersViewModel()
    @State private var skippedAlert: [SkippedItem] = []
    @State private var showSkipped = false
    @Binding var cartCount: Int

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if session.isGuest {
                EmptyStateView(icon: "bag", title: "My Orders",
                               message: "Sign in to view your order history.")
            } else if vm.isLoading && vm.orders.isEmpty {
                LoadingView()
            } else {
                content
            }
        }
        .navigationTitle("My Orders")
        .task {
            guard let t = session.token else { return }
            await vm.load(token: t, isGuest: session.isGuest)
        }
        .refreshable {
            guard let t = session.token else { return }
            await vm.load(token: t, isGuest: session.isGuest)
        }
        .alert("Some items were skipped", isPresented: $showSkipped) {
            Button("OK") {}
        } message: {
            Text(skippedAlert.map { "\($0.productTitle): \($0.reason.rawValue.lowercased())" }.joined(separator: "\n"))
        }
    }

    private var content: some View {
        ScrollView {
            VStack(spacing: Theme.Spacing.lg) {
                if let err = vm.errorMsg {
                    ErrorBanner(message: err) { Task {
                        guard let t = session.token else { return }
                        await vm.load(token: t, isGuest: session.isGuest)
                    }}
                }

                // Buy It Again section (registered only)
                if !vm.buyAgain.isEmpty {
                    VStack(alignment: .leading, spacing: Theme.Spacing.md) {
                        SectionHeader(title: "Buy It Again")
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: Theme.Spacing.md) {
                                ForEach(vm.buyAgain, id: \.product.id) { item in
                                    buyAgainCard(item)
                                }
                            }
                            .padding(.horizontal, Theme.Spacing.lg)
                        }
                    }
                }

                // Order list
                if vm.orders.isEmpty && !vm.isLoading {
                    EmptyStateView(icon: "bag", title: "No orders yet",
                                   message: "Your completed orders will appear here.")
                        .frame(height: 300)
                } else {
                    ForEach(vm.orders) { order in
                        orderCard(order)
                    }
                }

                Spacer(minLength: Theme.Spacing.xxxl)
            }
            .padding(.top, Theme.Spacing.md)
        }
    }

    private func buyAgainCard(_ item: BuyAgainItem) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xs) {
            BookCoverView(title: item.product.title, coverUrl: item.product.coverUrl,
                         width: 90, height: 120)
            Text(item.product.title)
                .font(Theme.Font.micro).foregroundStyle(Theme.Color.text).lineLimit(2)
                .frame(width: 90, alignment: .leading)
            Button("Add to Cart") {
                guard let t = session.token else { return }
                Task {
                    _ = try? await APIClient.shared.addCartItem(
                        CartItemAddRequest(productId: item.product.id, quantity: 1), token: t)
                    cartCount += 1
                }
            }
            .font(Theme.Font.micro)
            .foregroundStyle(.white)
            .padding(.horizontal, Theme.Spacing.sm)
            .padding(.vertical, 4)
            .background(item.product.available ? Theme.Color.accent : Theme.Color.muted)
            .cornerRadius(Theme.Radius.sm)
            .disabled(!item.product.available)
        }
        .frame(width: 90)
    }

    private func orderCard(_ order: OrderSummary) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(order.orderNo).font(Theme.Font.captionMed).foregroundStyle(Theme.Color.muted)
                    Text(statusLabel(order.status)).font(Theme.Font.bodyMed)
                        .foregroundStyle(statusColor(order.status))
                }
                Spacer()
                Text(order.totalAmount.inr).font(Theme.Font.title3).foregroundStyle(Theme.Color.text)
            }

            Text("\(order.itemCount) item\(order.itemCount == 1 ? "" : "s")")
                .font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)

            // Items preview
            ForEach(order.items.prefix(2)) { item in
                Text("• \(item.productTitle) × \(item.quantity)")
                    .font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
            }
            if order.items.count > 2 {
                Text("+ \(order.items.count - 2) more…").font(Theme.Font.micro).foregroundStyle(Theme.Color.muted)
            }

            HStack(spacing: Theme.Spacing.sm) {
                Button("View Details") { router.push(.orderDetail(id: order.id)) }
                    .buttonStyle(SecondaryButtonStyle())

                if [.confirmed, .shipped, .delivered].contains(order.status) {
                    Button("Buy Again") {
                        guard let t = session.token else { return }
                        Task {
                            let (cart, skipped) = await vm.buyItAgain(orderId: order.id, token: t)
                            cartCount = cart?.itemCount ?? cartCount
                            if !skipped.isEmpty { skippedAlert = skipped; showSkipped = true }
                        }
                    }
                    .buttonStyle(GhostButtonStyle())
                }
            }
        }
        .padding(Theme.Spacing.lg)
        .cardStyle()
        .padding(.horizontal, Theme.Spacing.lg)
    }

    private func statusLabel(_ s: OrderStatus) -> String {
        switch s {
        case .pendingPayment:  return "Pending Payment"
        case .confirmed:       return "Confirmed"
        case .shipped:         return "Shipped"
        case .delivered:       return "Delivered"
        case .cancelled:       return "Cancelled"
        case .returnRequested: return "Return Requested"
        case .returned:        return "Returned"
        }
    }
    private func statusColor(_ s: OrderStatus) -> Color {
        switch s {
        case .confirmed, .delivered: return Theme.Color.success
        case .cancelled, .returned:  return Theme.Color.danger
        case .returnRequested:       return Theme.Color.warning
        default:                     return Theme.Color.muted
        }
    }
}

// MARK: - Order Detail View
@Observable
final class OrderDetailViewModel {
    var order: Order? = nil
    var isLoading = false
    var isCancelling = false
    var errorMsg: String? = nil

    @MainActor
    func load(orderId: Int, token: String) async {
        isLoading = true
        errorMsg = nil
        order = try? await APIClient.shared.getOrder(id: orderId, token: token)
        isLoading = false
    }

    @MainActor
    func cancel(orderId: Int, token: String) async {
        isCancelling = true
        order = try? await APIClient.shared.cancelOrder(id: orderId, token: token)
        isCancelling = false
    }
}

struct OrderDetailView: View {
    let orderId: Int
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = OrderDetailViewModel()
    @Binding var cartCount: Int

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if vm.isLoading { LoadingView() }
            else if let order = vm.order { content(order) }
            else if let err = vm.errorMsg {
                EmptyStateView(icon: "exclamationmark.circle", title: "Error", message: err)
            }
        }
        .navigationTitle("Order Detail")
        .task {
            guard let t = session.token else { return }
            await vm.load(orderId: orderId, token: t)
        }
    }

    private func content(_ order: Order) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Spacing.lg) {
                // Status + no
                HStack {
                    VStack(alignment: .leading) {
                        Text(order.orderNo).font(Theme.Font.captionMed).foregroundStyle(Theme.Color.muted)
                        Text(order.status.rawValue).font(Theme.Font.title3).foregroundStyle(Theme.Color.text)
                    }
                    Spacer()
                    Text(order.totalAmount.inr).font(Theme.Font.title2).foregroundStyle(Theme.Color.text)
                }
                .padding(Theme.Spacing.lg)
                .cardStyle()
                .padding(.horizontal, Theme.Spacing.lg)

                // Items
                VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                    Text("Items").font(Theme.Font.title3).foregroundStyle(Theme.Color.text)
                        .padding(.horizontal, Theme.Spacing.lg)
                    ForEach(order.items) { item in
                        HStack {
                            Text(item.productTitle).font(Theme.Font.bodyMed).foregroundStyle(Theme.Color.text)
                            Spacer()
                            Text("\(item.quantity) × \(item.unitPrice.inr)").font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                        }
                        .padding(Theme.Spacing.md)
                        .cardStyle()
                        .padding(.horizontal, Theme.Spacing.lg)
                    }
                }

                // Pricing
                VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                    Text("Price Summary").font(Theme.Font.title3).foregroundStyle(Theme.Color.text)
                        .padding(.horizontal, Theme.Spacing.lg)
                    let summary = CartSummary(itemCount: order.itemCount, subtotal: order.subtotal,
                                             couponCode: order.couponCode, couponDiscount: order.couponDiscount,
                                             taxRatePct: 18, taxAmount: order.taxAmount,
                                             deliveryCharge: 0, totalAmount: order.totalAmount,
                                             currency: order.currency, deliveryBy: order.deliveryBy ?? "")
                    PriceSummaryView(summary: summary)
                        .padding(.horizontal, Theme.Spacing.lg)
                }

                // Address
                VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                    Text("Shipping Address").font(Theme.Font.title3).foregroundStyle(Theme.Color.text)
                    let a = order.shippingAddress
                    Text("\(a.fullName)\n\(a.line1)\(a.line2.map { ", \($0)" } ?? "")\n\(a.city), \(a.state) \(a.postalCode)\n\(a.phone)")
                        .font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                }
                .padding(Theme.Spacing.lg)
                .cardStyle()
                .padding(.horizontal, Theme.Spacing.lg)

                // Cancel button
                if [.pendingPayment, .confirmed].contains(order.status) {
                    Button(vm.isCancelling ? "Cancelling…" : "Cancel Order") {
                        guard let t = session.token else { return }
                        Task { await vm.cancel(orderId: orderId, token: t) }
                    }
                    .buttonStyle(SecondaryButtonStyle())
                    .padding(.horizontal, Theme.Spacing.lg)
                    .disabled(vm.isCancelling)
                }

                Spacer(minLength: Theme.Spacing.xxxl)
            }
            .padding(.top, Theme.Spacing.md)
        }
    }
}
