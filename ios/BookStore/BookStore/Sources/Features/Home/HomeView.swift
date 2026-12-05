import SwiftUI
import Observation

// MARK: - S2 HomeViewModel
@Observable
final class HomeViewModel {
    var sections: HomeSections? = nil
    var categories: [Category] = []
    var selectedCategory: Int? = nil
    var searchText = ""
    var isLoading = false
    var errorMsg: String? = nil
    var cartCount = 0

    @MainActor
    func load(token: String?) async {
        isLoading = true
        errorMsg = nil
        async let cats = loadCategories()
        async let secs = loadSections(token: token)
        _ = await (cats, secs)
        isLoading = false
    }

    @MainActor
    private func loadCategories() async {
        do { categories = try await APIClient.shared.listCategories() }
        catch { /* non-fatal */ }
    }

    @MainActor
    private func loadSections(token: String?) async {
        do { sections = try await APIClient.shared.getHome(limit: 10, token: token) }
        catch let e as APIError {
            errorMsg = e.errorDescription
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    @MainActor
    func refreshCart(token: String) async {
        do { let c = try await APIClient.shared.getCart(token: token); cartCount = c.itemCount }
        catch { cartCount = 0 }
    }
}

// MARK: - S2 HomeView
struct HomeView: View {
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = HomeViewModel()
    @Binding var cartCount: Int
    var showAuth: () -> Void

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if vm.isLoading && vm.sections == nil {
                LoadingView()
            } else {
                scrollContent
            }
        }
        .navigationTitle("Book Worm")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { cartToolbar }
        .task {
            // Brief wait ensures guest session token is stored before first load
            if session.token == nil { try? await Task.sleep(nanoseconds: 500_000_000) }
            await loadAll()
        }
        .refreshable { await loadAll() }
        .onChange(of: cartCount) { _, c in vm.cartCount = c }
    }

    private var scrollContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Spacing.xl) {
                // Search field
                SearchField(text: $vm.searchText, onSubmit: pushSearch)
                    .padding(.horizontal, Theme.Spacing.lg)

                // Category chips
                if !vm.categories.isEmpty {
                    CategoryChipsBar(categories: vm.categories, selected: Binding(
                        get: { vm.selectedCategory },
                        set: { vm.selectedCategory = $0; if let id = $0 { pushCategory(id) } }
                    ))
                }

                // Error banner
                if let err = vm.errorMsg {
                    ErrorBanner(message: err, onRetry: { Task { await loadAll() } })
                }

                // Three home carousels
                if let s = vm.sections {
                    if !s.recommended.isEmpty {
                        carousel(title: "Recommended for You", books: s.recommended)
                    }
                    if !s.bestsellers.isEmpty {
                        carousel(title: "Bestsellers this Month", books: s.bestsellers)
                    }
                    if !s.newLaunches.isEmpty {
                        carousel(title: "New Launches", books: s.newLaunches)
                    }
                }

                Spacer(minLength: Theme.Spacing.xxxl)
            }
            .padding(.top, Theme.Spacing.md)
        }
    }

    @ToolbarContentBuilder
    private var cartToolbar: some ToolbarContent {
        ToolbarItem(placement: .navigationBarTrailing) {
            CartBadgeButton(itemCount: cartCount) { router.push(.cart) }
        }
    }

    private func carousel(title: String, books: [ProductSummary]) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.md) {
            SectionHeader(title: title,
                          actionTitle: "See All",
                          action: { router.push(.productList(filter: ProductListFilter(title: title))) })
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: Theme.Spacing.md) {
                    ForEach(books) { book in
                        BookCard(book: book) {
                            router.push(.productDetail(id: book.id))
                        }
                    }
                }
                .padding(.horizontal, Theme.Spacing.lg)
            }
        }
    }

    private func loadAll() async {
        await vm.load(token: session.token)
        if let t = session.token { await vm.refreshCart(token: t) }
    }

    private func pushSearch() {
        guard !vm.searchText.isEmpty else { return }
        router.push(.productList(filter: ProductListFilter(title: "Search: \(vm.searchText)", query: vm.searchText)))
    }

    private func pushCategory(_ id: Int) {
        let name = vm.categories.first(where: { $0.id == id })?.name ?? "Books"
        router.push(.productList(filter: ProductListFilter(title: name, categoryId: id)))
    }
}

#Preview {
    NavigationStack {
        HomeView(cartCount: .constant(2), showAuth: {})
            .environment(SessionStore())
            .environment(AppRouter())
    }
}
