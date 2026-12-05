import SwiftUI
import Observation

// MARK: - S4 BrowseViewModel
@Observable
final class BrowseViewModel {
    var categories: [Category] = []
    var brands: [Brand] = []
    var isLoading = false
    var errorMsg: String? = nil

    @MainActor
    func load() async {
        isLoading = true
        errorMsg = nil
        do {
            async let cats = APIClient.shared.listCategories()
            async let brds = APIClient.shared.listBrands()
            categories = try await cats
            brands = try await brds
        } catch let e as APIError {
            errorMsg = e.errorDescription
        } catch {
            errorMsg = error.localizedDescription
        }
        isLoading = false
    }
}

// MARK: - S4 BrowseView
struct BrowseView: View {
    @Environment(AppRouter.self) private var router
    @State private var vm = BrowseViewModel()
    @State private var searchText = ""
    @Binding var cartCount: Int
    var showAuth: () -> Void

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if vm.isLoading {
                LoadingView()
            } else {
                List {
                    if let err = vm.errorMsg {
                        ErrorBanner(message: err, onRetry: { Task { await vm.load() } })
                            .listRowBackground(Color.clear).listRowSeparator(.hidden)
                    }

                    Section {
                        SearchField(text: $searchText, placeholder: "Search books, authors…") {
                            if !searchText.isEmpty {
                                router.push(.productList(filter: ProductListFilter(title: "Search: \(searchText)", query: searchText)))
                            }
                        }
                        .padding(.vertical, Theme.Spacing.xs)
                    }
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)

                    Section(header: Text("Categories").sectionHeader().padding(.leading, -Theme.Spacing.lg)) {
                        ForEach(vm.categories) { cat in
                            HStack {
                                Image(systemName: "tag")
                                    .foregroundStyle(Theme.Color.accent)
                                Text(cat.name)
                                    .foregroundStyle(Theme.Color.text)
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .foregroundStyle(Theme.Color.muted)
                                    .font(.caption)
                            }
                            .contentShape(Rectangle())
                            .onTapGesture {
                                router.push(.productList(filter: ProductListFilter(title: cat.name, categoryId: cat.id)))
                            }
                        }
                    }
                    .listRowBackground(Theme.Color.surface)

                    Section(header: Text("Publishers").sectionHeader().padding(.leading, -Theme.Spacing.lg)) {
                        ForEach(vm.brands) { brand in
                            HStack {
                                Image(systemName: "building.columns")
                                    .foregroundStyle(Theme.Color.accent)
                                Text(brand.name)
                                    .foregroundStyle(Theme.Color.text)
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .foregroundStyle(Theme.Color.muted)
                                    .font(.caption)
                            }
                            .contentShape(Rectangle())
                            .onTapGesture {
                                router.push(.productList(filter: ProductListFilter(title: brand.name, brandId: brand.id)))
                            }
                        }
                    }
                    .listRowBackground(Theme.Color.surface)

                    Section {
                        Button {
                            router.push(.writers)
                        } label: {
                            HStack {
                                Image(systemName: "person.2").foregroundStyle(Theme.Color.accent)
                                Text("All Authors / Writers").foregroundStyle(Theme.Color.text)
                                Spacer()
                                Image(systemName: "chevron.right").foregroundStyle(Theme.Color.muted).font(.caption)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                    .listRowBackground(Theme.Color.surface)
                }
                .listStyle(.insetGrouped)
                .scrollContentBackground(.hidden)
                .background(Theme.Color.bg)
            }
        }
        .navigationTitle("Browse")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                CartBadgeButton(itemCount: cartCount) { router.push(.cart) }
            }
        }
        .task { await vm.load() }
        .refreshable { await vm.load() }
    }
}

#Preview {
    NavigationStack {
        BrowseView(cartCount: .constant(0), showAuth: {})
            .environment(AppRouter())
    }
}
