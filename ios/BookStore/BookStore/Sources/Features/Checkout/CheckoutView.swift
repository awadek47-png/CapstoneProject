import SwiftUI
import Observation

// MARK: - S11 CheckoutViewModel
@Observable
final class CheckoutViewModel {
    var addresses: [Address] = []
    var selectedAddressId: Int? = nil
    var summary: CartSummary? = nil
    var couponCode = ""
    var couponError: String? = nil
    var couponApplied = false
    var isLoading = false
    var errorMsg: String? = nil
    var isPlacingOrder = false
    var showAddressForm = false

    @MainActor
    func load(token: String) async {
        isLoading = true
        errorMsg = nil
        do {
            addresses = try await APIClient.shared.listAddresses(token: token)
            selectedAddressId = addresses.first(where: { $0.isDefault })?.id ?? addresses.first?.id
            await refreshSummary(token: token)
        } catch let e as APIError { errorMsg = e.errorDescription
        } catch { errorMsg = error.localizedDescription }
        isLoading = false
    }

    @MainActor
    func refreshSummary(token: String) async {
        summary = try? await APIClient.shared.getCartSummary(addressId: selectedAddressId, token: token)
    }

    @MainActor
    func applyCoupon(token: String) async {
        guard !couponCode.isEmpty else { return }
        couponError = nil
        do {
            summary = try await APIClient.shared.applyCoupon(code: couponCode.uppercased(), token: token)
            couponApplied = true
        } catch let e as APIError {
            couponError = e.errorDescription
        } catch {
            couponError = error.localizedDescription
        }
    }

    @MainActor
    func removeCoupon(token: String) async {
        summary = try? await APIClient.shared.removeCoupon(token: token)
        couponCode = ""; couponApplied = false; couponError = nil
    }

    @MainActor
    func placeOrder(token: String) async -> Order? {
        guard let addrId = selectedAddressId else { errorMsg = "Please select an address."; return nil }
        isPlacingOrder = true
        errorMsg = nil
        defer { isPlacingOrder = false }
        do {
            return try await APIClient.shared.createOrder(addressId: addrId, token: token)
        } catch let e as APIError {
            errorMsg = e.errorDescription
        } catch {
            errorMsg = error.localizedDescription
        }
        return nil
    }
}

// MARK: - S11 CheckoutView
struct CheckoutView: View {
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = CheckoutViewModel()
    @Binding var cartCount: Int

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if vm.isLoading {
                LoadingView()
            } else {
                scrollContent
            }
        }
        .navigationTitle("Checkout")
        .task { await load() }
    }

    private var scrollContent: some View {
        ScrollView {
            VStack(spacing: Theme.Spacing.lg) {
                if let err = vm.errorMsg {
                    ErrorBanner(message: err, onRetry: nil)
                }

                // Address section
                addressSection

                // Coupon section
                couponSection

                // Price summary
                if let summary = vm.summary {
                    PriceSummaryView(summary: summary)
                        .padding(.horizontal, Theme.Spacing.lg)
                }

                // Pay Now button
                Button {
                    guard let t = session.token else { return }
                    Task {
                        if let order = await vm.placeOrder(token: t) {
                            cartCount = 0
                            router.push(.payment(orderId: order.id))
                        }
                    }
                } label: {
                    Text(vm.isPlacingOrder ? "Placing Order…" : "Pay Now")
                }
                .buttonStyle(PrimaryButtonStyle(isLoading: vm.isPlacingOrder))
                .padding(.horizontal, Theme.Spacing.lg)
                .disabled(vm.isPlacingOrder || vm.selectedAddressId == nil)

                Spacer(minLength: Theme.Spacing.xxxl)
            }
            .padding(.top, Theme.Spacing.md)
        }
    }

    // Address picker
    private var addressSection: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
            SectionHeader(title: "Delivery Address", actionTitle: "Add New") {
                router.push(.addressForm(existing: nil))
            }
            if vm.addresses.isEmpty {
                Text("No saved addresses. Add one above.")
                    .font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                    .padding(.horizontal, Theme.Spacing.lg)
            } else {
                ForEach(vm.addresses) { addr in
                    HStack(alignment: .top) {
                        Image(systemName: vm.selectedAddressId == addr.id ? "largecircle.fill.circle" : "circle")
                            .foregroundStyle(Theme.Color.accent)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(addr.fullName).font(Theme.Font.bodyMed).foregroundStyle(Theme.Color.text)
                            Text(addr.displaySummary).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                            Text(addr.phone).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                        }
                        Spacer()
                        if addr.isDefault {
                            Text("Default").font(Theme.Font.micro).chipStyle(isSelected: true)
                        }
                    }
                    .padding(Theme.Spacing.md)
                    .cardStyle()
                    .padding(.horizontal, Theme.Spacing.lg)
                    .contentShape(Rectangle())
                    .onTapGesture {
                        vm.selectedAddressId = addr.id
                        if let t = session.token {
                            Task { await vm.refreshSummary(token: t) }
                        }
                    }
                }
            }
        }
    }

    // Coupon field
    private var couponSection: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
            Text("Coupon Code").font(Theme.Font.captionMed).foregroundStyle(Theme.Color.muted)
                .padding(.horizontal, Theme.Spacing.lg)

            HStack(spacing: Theme.Spacing.sm) {
                TextField("e.g. FLAT100", text: $vm.couponCode)
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    .padding(Theme.Spacing.md)
                    .background(Theme.Color.surface2)
                    .cornerRadius(Theme.Radius.sm)
                    .foregroundStyle(Theme.Color.text)

                if vm.couponApplied {
                    Button("Remove") {
                        guard let t = session.token else { return }
                        Task { await vm.removeCoupon(token: t) }
                    }
                    .foregroundStyle(Theme.Color.danger).font(Theme.Font.captionMed)
                } else {
                    Button("Apply") {
                        guard let t = session.token else { return }
                        Task { await vm.applyCoupon(token: t) }
                    }
                    .foregroundStyle(Theme.Color.accent).font(Theme.Font.captionMed)
                }
            }
            .padding(.horizontal, Theme.Spacing.lg)

            if vm.couponApplied {
                HStack {
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.Color.success)
                    Text("Coupon applied!").font(Theme.Font.micro).foregroundStyle(Theme.Color.success)
                }
                .padding(.horizontal, Theme.Spacing.lg)
            }
            if let err = vm.couponError {
                Text(err).font(Theme.Font.micro).foregroundStyle(Theme.Color.danger)
                    .padding(.horizontal, Theme.Spacing.lg)
            }
        }
    }

    private func load() async {
        guard let t = session.token else { return }
        await vm.load(token: t)
    }
}

// MARK: - Address Form (re-used from Checkout and Profile)
struct AddressFormView: View {
    let existing: Address?
    @Environment(SessionStore.self) private var session
    @Environment(\.dismiss) private var dismiss

    @State private var firstName = ""
    @State private var lastName = ""
    @State private var line1 = ""
    @State private var line2 = ""
    @State private var city = ""
    @State private var state = ""
    @State private var country = "India"
    @State private var postalCode = ""
    @State private var phone = ""
    @State private var email = ""
    @State private var isDefault = false
    @State private var isSaving = false
    @State private var errorMsg: String? = nil

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            Form {
                Section("Name") {
                    FormField(label: "First Name", text: $firstName, placeholder: "Asha")
                    FormField(label: "Last Name",  text: $lastName,  placeholder: "Rao")
                }
                .listRowBackground(Theme.Color.surface)

                Section("Address") {
                    FormField(label: "Address Line 1", text: $line1, placeholder: "12 MG Road")
                    FormField(label: "Address Line 2 (optional)", text: $line2, placeholder: "Indiranagar")
                    FormField(label: "City",    text: $city,       placeholder: "Bengaluru")
                    FormField(label: "State",   text: $state,      placeholder: "Karnataka")
                    FormField(label: "Country", text: $country,    placeholder: "India")
                    FormField(label: "PIN Code",text: $postalCode, placeholder: "560038", keyboard: .numberPad)
                }
                .listRowBackground(Theme.Color.surface)

                Section("Contact") {
                    FormField(label: "Phone",          text: $phone, placeholder: "9876543210", keyboard: .phonePad)
                    FormField(label: "Email (optional)",text: $email,placeholder: "you@example.com", keyboard: .emailAddress)
                }
                .listRowBackground(Theme.Color.surface)

                Section {
                    Toggle("Set as default address", isOn: $isDefault)
                        .tint(Theme.Color.accent)
                        .foregroundStyle(Theme.Color.text)
                }
                .listRowBackground(Theme.Color.surface)

                if let err = errorMsg {
                    Section {
                        Text(err).foregroundStyle(Theme.Color.danger).font(Theme.Font.caption)
                    }
                    .listRowBackground(Theme.Color.surface)
                }

                Section {
                    Button(isSaving ? "Saving…" : "Save Address") {
                        Task { await save() }
                    }
                    .buttonStyle(PrimaryButtonStyle(isLoading: isSaving))
                    .disabled(isSaving)
                }
                .listRowBackground(Color.clear)
            }
            .scrollContentBackground(.hidden)
            .background(Theme.Color.bg)
        }
        .navigationTitle(existing == nil ? "New Address" : "Edit Address")
        .onAppear { prefill() }
    }

    private func prefill() {
        guard let a = existing else { return }
        firstName = a.firstName; lastName = a.lastName; line1 = a.line1
        line2 = a.line2 ?? ""; city = a.city; state = a.state
        country = a.country; postalCode = a.postalCode
        phone = a.phone; email = a.email ?? ""; isDefault = a.isDefault
    }

    private func save() async {
        guard let t = session.token else { return }
        guard !firstName.isEmpty, !lastName.isEmpty, !line1.isEmpty,
              !city.isEmpty, !state.isEmpty, !postalCode.isEmpty, !phone.isEmpty else {
            errorMsg = "Please fill in all required fields."
            return
        }
        isSaving = true
        errorMsg = nil
        let req = AddressRequest(firstName: firstName, lastName: lastName, line1: line1,
                                 line2: line2.isEmpty ? nil : line2, city: city, state: state,
                                 country: country, postalCode: postalCode, phone: phone,
                                 email: email.isEmpty ? nil : email, isDefault: isDefault)
        do {
            if let ex = existing {
                _ = try await APIClient.shared.updateAddress(req, id: ex.id, token: t)
            } else {
                _ = try await APIClient.shared.createAddress(req, token: t)
            }
            dismiss()
        } catch let e as APIError {
            errorMsg = e.errorDescription
        } catch {
            errorMsg = error.localizedDescription
        }
        isSaving = false
    }
}
