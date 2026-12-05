import SwiftUI
import Observation

// MARK: - S9 WishlistViewModel
@Observable
final class WishlistViewModel {
    var items: [WishlistItem] = []
    var isLoading = false
    var errorMsg: String? = nil

    @MainActor
    func load(token: String) async {
        isLoading = true
        errorMsg = nil
        do {
            let w = try await APIClient.shared.getWishlist(token: token)
            items = w.items
        } catch let e as APIError {
            if e.isGuestNotAllowed { errorMsg = "GUEST_NOT_ALLOWED" }
            else { errorMsg = e.errorDescription }
        } catch { errorMsg = error.localizedDescription }
        isLoading = false
    }

    @MainActor
    func remove(productId: Int, token: String) async {
        try? await APIClient.shared.removeWishlistItem(productId: productId, token: token)
        items.removeAll { $0.product.id == productId }
    }
}

// MARK: - S9 WishlistView
struct WishlistView: View {
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = WishlistViewModel()
    var showAuth: () -> Void

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            Group {
                if session.isGuest {
                    EmptyStateView(
                        icon: "heart",
                        title: "Your Wishlist",
                        message: "Sign in to save books to your wishlist.",
                        buttonTitle: "Sign In",
                        action: showAuth
                    )
                } else if vm.isLoading {
                    LoadingView()
                } else if vm.items.isEmpty {
                    EmptyStateView(icon: "heart", title: "Wishlist is empty",
                                   message: "Tap the heart on any book to save it here.")
                } else {
                    list
                }
            }
        }
        .navigationTitle("My Wishlist")
        .task { await loadIfNeeded() }
        .refreshable { await loadIfNeeded() }
    }

    private var list: some View {
        List {
            ForEach(vm.items, id: \.product.id) { item in
                BookRow(
                    book: item.product,
                    onAuthorTap: { a in router.push(.writerDetail(id: a.id)) },
                    onCategoryTap: { c in router.push(.productList(filter: ProductListFilter(title: c.name, categoryId: c.id))) },
                    onTap: { router.push(.productDetail(id: item.product.id)) }
                )
                .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                    Button(role: .destructive) {
                        guard let t = session.token else { return }
                        Task { await vm.remove(productId: item.product.id, token: t) }
                    } label: {
                        Label("Remove", systemImage: "trash")
                    }
                }
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .background(Theme.Color.bg)
    }

    private func loadIfNeeded() async {
        guard let t = session.token, !session.isGuest else { return }
        await vm.load(token: t)
    }
}

#Preview {
    NavigationStack {
        WishlistView(showAuth: {})
            .environment(SessionStore())
            .environment(AppRouter())
    }
}
