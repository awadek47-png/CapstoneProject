import SwiftUI
import Observation

// MARK: - FilterSheet model
struct ProductFilter: Equatable {
    var language: String? = nil
    var format: ProductFormat? = nil
    var minPrice: Double? = nil
    var maxPrice: Double? = nil
    var sort: ProductSort = .relevance
}

// MARK: - S3: Filter Sheet + Sort
struct FilterSheet: View {
    @Binding var filter: ProductFilter
    @Environment(\.dismiss) private var dismiss

    private let languages = ["English", "Hindi", "Marathi"]
    private let formats: [ProductFormat] = [.paperback, .hardcover, .ebook, .audiobook]
    private let sorts: [ProductSort] = [.relevance, .priceAsc, .priceDesc, .ratingDesc, .newest, .bestselling]

    @State private var draft: ProductFilter

    init(filter: Binding<ProductFilter>) {
        _filter = filter
        _draft = State(initialValue: filter.wrappedValue)
    }

    var body: some View {
        NavigationStack {
            ZStack {
                Theme.Color.bg.ignoresSafeArea()
                Form {
                    Section("Language") {
                        ForEach(languages, id: \.self) { lang in
                            HStack {
                                Text(lang).foregroundStyle(Theme.Color.text)
                                Spacer()
                                if draft.language == lang {
                                    Image(systemName: "checkmark").foregroundStyle(Theme.Color.accent)
                                }
                            }
                            .contentShape(Rectangle())
                            .onTapGesture { draft.language = draft.language == lang ? nil : lang }
                        }
                    }
                    .listRowBackground(Theme.Color.surface)

                    Section("Format") {
                        ForEach(formats, id: \.self) { fmt in
                            HStack {
                                Text(fmt.rawValue.capitalized).foregroundStyle(Theme.Color.text)
                                Spacer()
                                if draft.format == fmt {
                                    Image(systemName: "checkmark").foregroundStyle(Theme.Color.accent)
                                }
                            }
                            .contentShape(Rectangle())
                            .onTapGesture { draft.format = draft.format == fmt ? nil : fmt }
                        }
                    }
                    .listRowBackground(Theme.Color.surface)

                    Section("Price Range (₹)") {
                        HStack {
                            Text("Min:").foregroundStyle(Theme.Color.muted)
                            TextField("0", value: $draft.minPrice, format: .number)
                                .keyboardType(.decimalPad)
                                .foregroundStyle(Theme.Color.text)
                        }
                        HStack {
                            Text("Max:").foregroundStyle(Theme.Color.muted)
                            TextField("∞", value: $draft.maxPrice, format: .number)
                                .keyboardType(.decimalPad)
                                .foregroundStyle(Theme.Color.text)
                        }
                    }
                    .listRowBackground(Theme.Color.surface)

                    Section("Sort By") {
                        ForEach(sorts, id: \.self) { s in
                            HStack {
                                Text(s.displayLabel).foregroundStyle(Theme.Color.text)
                                Spacer()
                                if draft.sort == s {
                                    Image(systemName: "checkmark").foregroundStyle(Theme.Color.accent)
                                }
                            }
                            .contentShape(Rectangle())
                            .onTapGesture { draft.sort = s }
                        }
                    }
                    .listRowBackground(Theme.Color.surface)
                }
                .scrollContentBackground(.hidden)
                .background(Theme.Color.bg)
            }
            .navigationTitle("Filters")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Reset") { draft = ProductFilter() }
                        .foregroundStyle(Theme.Color.accent)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Apply") { filter = draft; dismiss() }
                        .foregroundStyle(Theme.Color.accent)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

extension ProductSort {
    var displayLabel: String {
        switch self {
        case .relevance:  return "Relevance"
        case .priceAsc:   return "Price: Low to High"
        case .priceDesc:  return "Price: High to Low"
        case .ratingDesc: return "Top Rated"
        case .newest:     return "Newest"
        case .bestselling:return "Bestselling"
        }
    }
}

// MARK: - S5: ProductListViewModel
@Observable
final class ProductListViewModel {
    var products: [ProductSummary] = []
    var isLoading = false
    var errorMsg: String? = nil
    var page = 0
    var hasMore = true
    var totalElements = 0

    var filter: ProductListFilter = .init()
    var productFilter: ProductFilter = .init()

    @MainActor
    func load(reset: Bool = false, token: String?) async {
        if reset { page = 0; products = []; hasMore = true }
        guard hasMore else { return }
        isLoading = true
        errorMsg = nil
        do {
            let result = try await APIClient.shared.searchProducts(
                q: filter.query, category: filter.categoryId,
                brand: filter.brandId, author: filter.authorId,
                language: productFilter.language,
                format: productFilter.format?.rawValue,
                minPrice: productFilter.minPrice, maxPrice: productFilter.maxPrice,
                sort: productFilter.sort.rawValue,
                page: page, size: 20, token: token
            )
            if reset {
                products = result.content
            } else {
                products += result.content
            }
            totalElements = result.totalElements
            page += 1
            hasMore = page < result.totalPages
        } catch let e as APIError {
            errorMsg = e.errorDescription
        } catch {
            errorMsg = error.localizedDescription
        }
        isLoading = false
    }
}

// MARK: - S5: ProductListView
struct ProductListView: View {
    let filter: ProductListFilter
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = ProductListViewModel()
    @State private var showFilter = false
    @Binding var cartCount: Int
    var showAuth: () -> Void

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            Group {
                if vm.isLoading && vm.products.isEmpty {
                    LoadingView()
                } else if !vm.isLoading && vm.products.isEmpty && vm.errorMsg == nil {
                    EmptyStateView(icon: "books.vertical", title: "No books found",
                                   message: "Try adjusting your filters.")
                } else {
                    productList
                }
            }
        }
        .navigationTitle(filter.title)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                CartBadgeButton(itemCount: cartCount) { router.push(.cart) }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                Button { showFilter = true } label: {
                    Image(systemName: "slider.horizontal.3")
                        .foregroundStyle(Theme.Color.text)
                }
            }
        }
        .sheet(isPresented: $showFilter) {
            FilterSheet(filter: Binding(
                get: { vm.productFilter },
                set: { vm.productFilter = $0; Task { await vm.load(reset: true, token: session.token) } }
            ))
        }
        .task {
            vm.filter = filter
            await vm.load(reset: true, token: session.token)
        }
        .refreshable { await vm.load(reset: true, token: session.token) }
    }

    private var productList: some View {
        List {
            if let err = vm.errorMsg {
                ErrorBanner(message: err, onRetry: { Task { await vm.load(reset: true, token: session.token) } })
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
            }
            ForEach(vm.products) { book in
                BookRow(
                    book: book,
                    onAuthorTap: { author in router.push(.writerDetail(id: author.id)) },
                    onCategoryTap: { cat in
                        router.push(.productList(filter: ProductListFilter(title: cat.name, categoryId: cat.id)))
                    },
                    onTap: { router.push(.productDetail(id: book.id)) }
                )
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
                .padding(.vertical, Theme.Spacing.xs)
                .onAppear {
                    if book.id == vm.products.last?.id {
                        Task { await vm.load(token: session.token) }
                    }
                }
            }
            if vm.isLoading {
                HStack { Spacer(); ProgressView().tint(Theme.Color.accent); Spacer() }
                    .listRowBackground(Color.clear)
            }
        }
        .listStyle(.plain)
        .background(Theme.Color.bg)
        .scrollContentBackground(.hidden)
    }
}
