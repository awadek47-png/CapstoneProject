import SwiftUI
import Observation

// MARK: - S15 ProfileViewModel
@Observable
final class ProfileViewModel {
    var profile: MemberProfile? = nil
    var addresses: [Address] = []
    var wallet: Wallet? = nil
    var walletTxns: [WalletTransaction] = []
    var isLoading = false
    var errorMsg: String? = nil

    // Profile edit
    var firstName = ""
    var lastName = ""
    var phone = ""
    var isSavingProfile = false
    var profileSaved = false

    @MainActor
    func load(token: String, isGuest: Bool) async {
        isLoading = true
        errorMsg = nil
        do {
            profile = try await APIClient.shared.myProfile(token: token)
            firstName = profile?.firstName ?? ""
            lastName  = profile?.lastName ?? ""
            phone     = profile?.phone ?? ""
            addresses = (try? await APIClient.shared.listAddresses(token: token)) ?? []
            if !isGuest {
                wallet    = try? await APIClient.shared.getWallet(token: token)
                let txns  = try? await APIClient.shared.listWalletTransactions(token: token)
                walletTxns = txns?.content ?? []
            }
        } catch let e as APIError { errorMsg = e.errorDescription
        } catch { errorMsg = error.localizedDescription }
        isLoading = false
    }

    @MainActor
    func saveProfile(token: String) async {
        isSavingProfile = true
        profileSaved = false
        do {
            profile = try await APIClient.shared.updateProfile(
                ProfileUpdateRequest(firstName: firstName, lastName: lastName, phone: phone.isEmpty ? nil : phone),
                token: token)
            profileSaved = true
        } catch {}
        isSavingProfile = false
    }

    @MainActor
    func deleteAddress(id: Int, token: String) async {
        try? await APIClient.shared.deleteAddress(id: id, token: token)
        addresses.removeAll { $0.id == id }
    }
}

// MARK: - S15 ProfileView
struct ProfileView: View {
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = ProfileViewModel()
    var showAuth: () -> Void

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if session.isGuest {
                guestProfile
            } else if vm.isLoading && vm.profile == nil {
                LoadingView()
            } else {
                memberProfile
            }
        }
        .navigationTitle("Profile")
        .task {
            guard let t = session.token else { return }
            await vm.load(token: t, isGuest: session.isGuest)
        }
        .refreshable {
            guard let t = session.token else { return }
            await vm.load(token: t, isGuest: session.isGuest)
        }
    }

    // Guest profile: invite to sign in
    private var guestProfile: some View {
        VStack(spacing: Theme.Spacing.xl) {
            Spacer()
            Image(systemName: "person.circle")
                .font(.system(size: 72)).foregroundStyle(Theme.Color.muted)
            Text("Guest User").font(Theme.Font.title1).foregroundStyle(Theme.Color.text)
            Text("Sign in to access your profile, addresses, wishlist, and order history.")
                .font(Theme.Font.body).foregroundStyle(Theme.Color.muted)
                .multilineTextAlignment(.center).padding(.horizontal, Theme.Spacing.xxxl)
            Button("Sign In / Create Account", action: showAuth)
                .buttonStyle(PrimaryButtonStyle())
                .padding(.horizontal, Theme.Spacing.xxxl)
            Spacer()
        }
    }

    // Registered member profile
    private var memberProfile: some View {
        List {
            // Name / avatar
            Section {
                HStack(spacing: Theme.Spacing.md) {
                    Image(systemName: "person.circle.fill")
                        .font(.system(size: 56)).foregroundStyle(Theme.Color.accent)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(vm.profile?.displayName ?? "").font(Theme.Font.title2).foregroundStyle(Theme.Color.text)
                        Text(vm.profile?.email ?? "").font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                    }
                }
                .padding(.vertical, Theme.Spacing.sm)
            }
            .listRowBackground(Theme.Color.surface)

            // Edit profile
            Section("Account") {
                FormField(label: "First Name", text: $vm.firstName, placeholder: "Asha")
                FormField(label: "Last Name",  text: $vm.lastName,  placeholder: "Rao")
                FormField(label: "Phone",      text: $vm.phone,     placeholder: "9876543210", keyboard: .phonePad)

                if vm.profileSaved {
                    HStack {
                        Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.Color.success)
                        Text("Profile updated").font(Theme.Font.caption).foregroundStyle(Theme.Color.success)
                    }
                }

                Button(vm.isSavingProfile ? "Saving…" : "Save Changes") {
                    guard let t = session.token else { return }
                    Task { await vm.saveProfile(token: t) }
                }
                .foregroundStyle(Theme.Color.accent)
                .disabled(vm.isSavingProfile)
            }
            .listRowBackground(Theme.Color.surface)

            // Saved addresses
            Section(header:
                HStack {
                    Text("Saved Addresses").foregroundStyle(Theme.Color.text)
                    Spacer()
                    Button("Add") { router.push(.addressForm(existing: nil)) }
                        .foregroundStyle(Theme.Color.accent).font(Theme.Font.captionMed)
                }
            ) {
                if vm.addresses.isEmpty {
                    Text("No saved addresses.").font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                } else {
                    ForEach(vm.addresses) { addr in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(addr.fullName).font(Theme.Font.bodyMed).foregroundStyle(Theme.Color.text)
                            Text(addr.displaySummary).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                            if addr.isDefault {
                                Text("Default").font(Theme.Font.micro).chipStyle(isSelected: true)
                            }
                        }
                        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                            Button(role: .destructive) {
                                guard let t = session.token else { return }
                                Task { await vm.deleteAddress(id: addr.id, token: t) }
                            } label: { Label("Delete", systemImage: "trash") }

                            Button {
                                router.push(.addressForm(existing: addr))
                            } label: {
                                Label("Edit", systemImage: "pencil")
                            }
                            .tint(Theme.Color.accent)
                        }
                    }
                }
            }
            .listRowBackground(Theme.Color.surface)

            // Wallet
            if let w = vm.wallet {
                Section("Wallet") {
                    HStack {
                        Image(systemName: "wallet.pass.fill").foregroundStyle(Theme.Color.accent)
                        Text("Balance").foregroundStyle(Theme.Color.text)
                        Spacer()
                        Text(w.balance.inr).font(Theme.Font.title3).foregroundStyle(Theme.Color.success)
                    }
                    if !vm.walletTxns.isEmpty {
                        ForEach(vm.walletTxns.prefix(5)) { txn in
                            HStack {
                                Text(txn.txnType).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                                Spacer()
                                let sign = ["DEBIT"].contains(txn.txnType) ? "−" : "+"
                                Text("\(sign)\(txn.amount.inr)")
                                    .font(Theme.Font.captionMed)
                                    .foregroundStyle(sign == "+" ? Theme.Color.success : Theme.Color.text)
                            }
                        }
                    }
                }
                .listRowBackground(Theme.Color.surface)
            }

            // My Writers
            Section {
                Button {
                    router.push(.writers, to: .profile)
                } label: {
                    HStack {
                        Image(systemName: "person.2").foregroundStyle(Theme.Color.accent)
                        Text("My Writers (All Authors)").foregroundStyle(Theme.Color.text)
                        Spacer()
                        Image(systemName: "chevron.right").foregroundStyle(Theme.Color.muted).font(.caption)
                    }
                }
                .buttonStyle(.plain)
            }
            .listRowBackground(Theme.Color.surface)

            // Logout
            Section {
                Button(role: .destructive) {
                    Task { await session.logout() }
                } label: {
                    HStack {
                        Image(systemName: "arrow.backward.square")
                        Text("Log Out")
                    }
                }
            }
            .listRowBackground(Theme.Color.surface)
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(Theme.Color.bg)
    }
}

#Preview {
    NavigationStack {
        ProfileView(showAuth: {})
            .environment(SessionStore())
            .environment(AppRouter())
    }
}
