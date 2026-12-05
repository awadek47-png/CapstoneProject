import SwiftUI
import Observation

// MARK: - S12 PaymentViewModel
@Observable
final class PaymentViewModel {
    var order: Order? = nil
    var wallet: Wallet? = nil
    var selectedMethod: PaymentMethod = .creditCard
    var isLoading = false
    var errorMsg: String? = nil
    var paymentResult: Payment? = nil
    var isPaying = false

    // Card fields (never persisted)
    var cardNumber = ""
    var nameOnCard = ""
    var cvv = ""
    var expiryMonth = ""
    var expiryYear = ""
    // UPI
    var upiId = ""

    @MainActor
    func load(orderId: Int, token: String, isGuest: Bool) async {
        isLoading = true
        errorMsg = nil
        do {
            order = try await APIClient.shared.getOrder(id: orderId, token: token)
            if !isGuest {
                wallet = try? await APIClient.shared.getWallet(token: token)
            }
        } catch let e as APIError { errorMsg = e.errorDescription
        } catch { errorMsg = error.localizedDescription }
        isLoading = false
    }

    @MainActor
    func pay(orderId: Int, token: String) async -> Bool {
        let key = UUID().uuidString
        isPaying = true
        errorMsg = nil
        do {
            switch selectedMethod {
            case .creditCard, .debitCard:
                guard isCardValid else { errorMsg = "Please fill in all card fields correctly."; isPaying = false; return false }
                let req = CardPaymentRequest(
                    method: selectedMethod.rawValue,
                    cardNumber: cardNumber.replacingOccurrences(of: " ", with: ""),
                    nameOnCard: nameOnCard, cvv: cvv,
                    expiryMonth: Int(expiryMonth) ?? 0,
                    expiryYear: Int(expiryYear) ?? 0
                )
                paymentResult = try await APIClient.shared.payOrderCard(orderId: orderId, req: req, idempotencyKey: key, token: token)
            case .upi:
                guard !upiId.isEmpty else { errorMsg = "Please enter your UPI ID."; isPaying = false; return false }
                paymentResult = try await APIClient.shared.payOrderUPI(orderId: orderId,
                    req: UpiPaymentRequest(upiId: upiId), idempotencyKey: key, token: token)
            case .wallet:
                paymentResult = try await APIClient.shared.payOrderWallet(orderId: orderId, idempotencyKey: key, token: token)
            }
        } catch let e as APIError {
            errorMsg = e.errorDescription
            isPaying = false
            return false
        } catch {
            errorMsg = error.localizedDescription
            isPaying = false
            return false
        }
        isPaying = false
        return paymentResult?.status == .success
    }

    // Clear sensitive card data after attempt (never log)
    func clearCardData() {
        cardNumber = ""; nameOnCard = ""; cvv = ""; expiryMonth = ""; expiryYear = ""; upiId = ""
    }

    private var isCardValid: Bool {
        let num = cardNumber.replacingOccurrences(of: " ", with: "")
        return num.count >= 12 && !nameOnCard.isEmpty && cvv.count >= 3
            && (Int(expiryMonth) ?? 0) >= 1 && (Int(expiryYear) ?? 0) >= 2024
    }
}

// MARK: - S12 PaymentView
struct PaymentView: View {
    let orderId: Int
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = PaymentViewModel()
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
        .navigationTitle("Payment")
        .navigationBarBackButtonHidden(vm.isPaying)
        .task { await load() }
    }

    private func content(_ order: Order) -> some View {
        ScrollView {
            VStack(spacing: Theme.Spacing.lg) {
                // Payable amount
                VStack(spacing: Theme.Spacing.xs) {
                    Text("Payable Amount")
                        .font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                    Text(order.totalAmount.inr)
                        .font(Theme.Font.display).foregroundStyle(Theme.Color.text)
                }
                .padding(Theme.Spacing.xl)
                .cardStyle()
                .padding(.horizontal, Theme.Spacing.lg)

                // Error / decline banner
                if let err = vm.errorMsg {
                    ErrorBanner(message: err, retryTitle: "Dismiss") { vm.errorMsg = nil }
                }
                if let result = vm.paymentResult, result.status == .failed {
                    ErrorBanner(message: result.failureReason ?? "Payment declined.",
                                retryTitle: "Retry with new card") {
                        vm.paymentResult = nil
                        vm.clearCardData()
                    }
                }

                // Method picker
                Picker("Payment Method", selection: $vm.selectedMethod) {
                    Text("Credit Card").tag(PaymentMethod.creditCard)
                    Text("Debit Card").tag(PaymentMethod.debitCard)
                    Text("UPI").tag(PaymentMethod.upi)
                    if !session.isGuest {
                        Text("Wallet").tag(PaymentMethod.wallet)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, Theme.Spacing.lg)

                // Method-specific form
                switch vm.selectedMethod {
                case .creditCard, .debitCard:
                    cardForm
                case .upi:
                    upiForm
                case .wallet:
                    walletForm
                }

                // Pay Now button
                Button("Pay \(order.totalAmount.inr)") {
                    Task {
                        guard let t = session.token else { return }
                        let success = await vm.pay(orderId: orderId, token: t)
                        vm.clearCardData()
                        if success {
                            cartCount = 0
                            router.push(.success(orderId: orderId))
                        }
                    }
                }
                .buttonStyle(PrimaryButtonStyle(isLoading: vm.isPaying))
                .padding(.horizontal, Theme.Spacing.lg)
                .disabled(vm.isPaying)

                Spacer(minLength: Theme.Spacing.xxxl)
            }
            .padding(.top, Theme.Spacing.md)
        }
    }

    // Card form - fields are write-only; not persisted or logged
    private var cardForm: some View {
        VStack(spacing: Theme.Spacing.md) {
            FormField(label: "Card Number", text: $vm.cardNumber, placeholder: "1234 5678 9012 3456", keyboard: .numberPad)
            FormField(label: "Name on Card", text: $vm.nameOnCard, placeholder: "ASHA RAO")
            HStack(spacing: Theme.Spacing.md) {
                FormField(label: "MM", text: $vm.expiryMonth, placeholder: "12", keyboard: .numberPad)
                FormField(label: "YYYY", text: $vm.expiryYear, placeholder: "2099", keyboard: .numberPad)
                FormField(label: "CVV", text: $vm.cvv, placeholder: "•••", isSecure: true)
            }
            Text("Card ending 0000 is always declined (test).")
                .font(Theme.Font.micro).foregroundStyle(Theme.Color.muted)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, Theme.Spacing.lg)
    }

    private var upiForm: some View {
        FormField(label: "UPI ID", text: $vm.upiId, placeholder: "yourname@okbank", keyboard: .emailAddress)
            .padding(.horizontal, Theme.Spacing.lg)
    }

    private var walletForm: some View {
        Group {
            if let w = vm.wallet {
                HStack {
                    Image(systemName: "wallet.pass.fill").foregroundStyle(Theme.Color.accent)
                    Text("Wallet Balance:").font(Theme.Font.bodyMed).foregroundStyle(Theme.Color.text)
                    Spacer()
                    Text(w.balance.inr).font(Theme.Font.title3).foregroundStyle(Theme.Color.success)
                }
                .padding(Theme.Spacing.lg)
                .cardStyle()
                .padding(.horizontal, Theme.Spacing.lg)
            } else {
                Text("Wallet balance not available.")
                    .font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                    .padding(.horizontal, Theme.Spacing.lg)
            }
        }
    }

    private func load() async {
        guard let t = session.token else { return }
        await vm.load(orderId: orderId, token: t, isGuest: session.isGuest)
    }
}

// MARK: - S13 SuccessViewModel
@Observable
final class SuccessViewModel {
    var order: Order? = nil
    var isLoading = false

    @MainActor
    func load(orderId: Int, token: String) async {
        isLoading = true
        order = try? await APIClient.shared.getOrder(id: orderId, token: token)
        isLoading = false
    }
}

// MARK: - S13 SuccessView
struct SuccessView: View {
    let orderId: Int
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = SuccessViewModel()

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if vm.isLoading { LoadingView() }
            else if let order = vm.order { content(order) }
        }
        .navigationTitle("Purchase Complete")
        .navigationBarBackButtonHidden(true)
        .task {
            guard let t = session.token else { return }
            await vm.load(orderId: orderId, token: t)
        }
    }

    private func content(_ order: Order) -> some View {
        ScrollView {
            VStack(spacing: Theme.Spacing.xl) {
                Spacer(minLength: Theme.Spacing.xxl)

                // Success icon
                Image(systemName: "checkmark.circle.fill")
                    .font(.system(size: 72))
                    .foregroundStyle(Theme.Color.success)

                Text("Your purchase of the following reads is successful")
                    .font(Theme.Font.title2)
                    .foregroundStyle(Theme.Color.text)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, Theme.Spacing.xl)

                // Order items
                ForEach(order.items) { item in
                    HStack {
                        Image(systemName: "book.closed.fill")
                            .foregroundStyle(Theme.Color.accent)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.productTitle).font(Theme.Font.bodyMed).foregroundStyle(Theme.Color.text)
                            Text("Qty: \(item.quantity) × \(item.unitPrice.inr)")
                                .font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                        }
                        Spacer()
                        Text(item.lineTotal.inr).font(Theme.Font.captionMed).foregroundStyle(Theme.Color.text)
                    }
                    .padding(Theme.Spacing.md)
                    .cardStyle()
                    .padding(.horizontal, Theme.Spacing.lg)
                }

                // Delivery info
                if let deliveryBy = order.deliveryBy {
                    HStack {
                        Image(systemName: "shippingbox.fill").foregroundStyle(Theme.Color.success)
                        Text(deliveryBy.deliveryDateFormatted)
                            .font(Theme.Font.caption).foregroundStyle(Theme.Color.success)
                    }
                }

                // Order number
                Text("Order #\(order.orderNo)")
                    .font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)

                Button("Continue Shopping") {
                    router.selectedTab = .home
                    router.popToRoot(tab: .home)
                }
                .buttonStyle(PrimaryButtonStyle())
                .padding(.horizontal, Theme.Spacing.lg)

                Spacer(minLength: Theme.Spacing.xxxl)
            }
        }
    }
}

#Preview("Success") {
    NavigationStack {
        SuccessView(orderId: 1)
            .environment(SessionStore())
            .environment(AppRouter())
    }
}
