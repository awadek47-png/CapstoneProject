import SwiftUI
import Observation

// MARK: - S7/S8 WritersViewModel
@Observable
final class WritersViewModel {
    var authors: [Author] = []
    var isLoading = false
    var errorMsg: String? = nil
    var searchText = ""
    var page = 0
    var hasMore = true

    @MainActor
    func load(reset: Bool = false) async {
        if reset { page = 0; authors = []; hasMore = true }
        guard hasMore else { return }
        isLoading = true
        errorMsg = nil
        do {
            let result = try await APIClient.shared.listAuthors(
                q: searchText.isEmpty ? nil : searchText,
                page: page, size: 20
            )
            if reset { authors = result.content } else { authors += result.content }
            page += 1
            hasMore = page < result.totalPages
        } catch let e as APIError { errorMsg = e.errorDescription
        } catch { errorMsg = error.localizedDescription }
        isLoading = false
    }
}

// MARK: - S7 WritersView (My Writers)
struct WritersView: View {
    @Environment(AppRouter.self) private var router
    @State private var vm = WritersViewModel()
    @Binding var cartCount: Int
    var showAuth: () -> Void

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            VStack(spacing: 0) {
                SearchField(text: $vm.searchText,
                            placeholder: "Search authors…") {
                    Task { await vm.load(reset: true) }
                }
                .padding(Theme.Spacing.lg)
                .onChange(of: vm.searchText) { _, _ in
                    Task { await vm.load(reset: true) }
                }

                if vm.isLoading && vm.authors.isEmpty {
                    LoadingView()
                } else if vm.authors.isEmpty {
                    EmptyStateView(icon: "person.2", title: "No authors found")
                } else {
                    List {
                        ForEach(vm.authors) { author in
                            HStack(spacing: Theme.Spacing.md) {
                                BookCoverView(title: author.name, coverUrl: author.photoUrl,
                                             width: 44, height: 44, cornerRadius: Theme.Radius.full)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(author.name)
                                        .font(Theme.Font.bodyMed)
                                        .foregroundStyle(Theme.Color.text)
                                    if let bio = author.bio {
                                        Text(bio).font(Theme.Font.micro)
                                            .foregroundStyle(Theme.Color.muted)
                                            .lineLimit(1)
                                    }
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .foregroundStyle(Theme.Color.muted).font(.caption)
                            }
                            .contentShape(Rectangle())
                            .onTapGesture { router.push(.writerDetail(id: author.id)) }
                            .onAppear {
                                if author.id == vm.authors.last?.id {
                                    Task { await vm.load() }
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
        }
        .navigationTitle("Authors")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                CartBadgeButton(itemCount: cartCount) { router.push(.cart) }
            }
        }
        .task { await vm.load(reset: true) }
        .refreshable { await vm.load(reset: true) }
    }
}

// MARK: - S8 WriterDetailViewModel
@Observable
final class WriterDetailViewModel {
    var author: AuthorDetail? = nil
    var isLoading = false
    var errorMsg: String? = nil

    @MainActor
    func load(authorId: Int, token: String?) async {
        isLoading = true
        errorMsg = nil
        do {
            author = try await APIClient.shared.getAuthor(id: authorId, token: token)
        } catch let e as APIError { errorMsg = e.errorDescription
        } catch { errorMsg = error.localizedDescription }
        isLoading = false
    }
}

// MARK: - S8 WriterDetailView
struct WriterDetailView: View {
    let authorId: Int
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = WriterDetailViewModel()
    @Binding var cartCount: Int
    var showAuth: () -> Void

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if vm.isLoading { LoadingView() }
            else if let a = vm.author { content(a) }
            else if let err = vm.errorMsg {
                EmptyStateView(icon: "exclamationmark.circle", title: "Error", message: err)
            }
        }
        .navigationTitle(vm.author?.name ?? "Author")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                CartBadgeButton(itemCount: cartCount) { router.push(.cart) }
            }
        }
        .task { await vm.load(authorId: authorId, token: session.token) }
    }

    private func content(_ a: AuthorDetail) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Spacing.xl) {
                // Author header
                HStack(spacing: Theme.Spacing.lg) {
                    BookCoverView(title: a.name, coverUrl: a.photoUrl,
                                 width: 80, height: 80, cornerRadius: Theme.Radius.full)
                    VStack(alignment: .leading, spacing: Theme.Spacing.xs) {
                        Text(a.name).font(Theme.Font.title1).foregroundStyle(Theme.Color.text)
                        if let bio = a.bio {
                            Text(bio).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                                .lineLimit(3)
                        }
                    }
                }
                .padding(Theme.Spacing.lg)

                // Books by this author
                if !a.books.isEmpty {
                    SectionHeader(title: "Books", actionTitle: "See All") {
                        router.push(.productList(filter: ProductListFilter(title: a.name, authorId: a.id)))
                    }
                    ForEach(a.books) { book in
                        BookRow(book: book,
                                onAuthorTap: { _ in },
                                onCategoryTap: { cat in
                                    router.push(.productList(filter: ProductListFilter(title: cat.name, categoryId: cat.id)))
                                },
                                onTap: { router.push(.productDetail(id: book.id)) })
                        .padding(.horizontal, Theme.Spacing.lg)
                        .padding(.vertical, Theme.Spacing.xs)
                    }
                }

                Spacer(minLength: Theme.Spacing.xxxl)
            }
        }
    }
}
