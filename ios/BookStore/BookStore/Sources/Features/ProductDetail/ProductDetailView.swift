import SwiftUI
import Observation

// MARK: - S6 ProductDetailViewModel
@Observable
final class ProductDetailViewModel {
    var product: ProductDetail? = nil
    var related: [ProductSummary] = []
    var reviews: [Review] = []
    var reviewPage = 0
    var hasMoreReviews = true
    var author: AuthorDetail? = nil
    var isLoading = false
    var errorMsg: String? = nil

    // Write review
    var reviewRating = 5
    var reviewComment = ""
    var reviewSubmitting = false
    var reviewError: String? = nil
    var reviewSuccess = false

    // Cart / Wishlist state
    var addingToCart = false
    var addedToCart = false
    var cartError: String? = nil
    var inWishlist = false
    var wishlistLoading = false

    @MainActor
    func load(productId: Int, token: String?) async {
        isLoading = true
        errorMsg = nil
        do {
            product = try await APIClient.shared.getProduct(id: productId, token: token)
            inWishlist = product?.inWishlist == true
            async let rel = APIClient.shared.getRelatedProducts(productId: productId, token: token)
            async let rev = APIClient.shared.listReviews(productId: productId)
            related = (try? await rel) ?? []
            let revPage = (try? await rev)
            reviews = revPage?.content ?? []
            hasMoreReviews = (revPage?.totalPages ?? 0) > 1
            reviewPage = 1

            // Load first author
            if let authorId = product?.authors.first?.id {
                author = try? await APIClient.shared.getAuthor(id: authorId, token: token)
            }
        } catch let e as APIError {
            errorMsg = e.errorDescription
        } catch {
            errorMsg = error.localizedDescription
        }
        isLoading = false
    }

    @MainActor
    func loadMoreReviews(productId: Int) async {
        guard hasMoreReviews else { return }
        if let page = try? await APIClient.shared.listReviews(productId: productId, page: reviewPage) {
            reviews += page.content
            reviewPage += 1
            hasMoreReviews = reviewPage < page.totalPages
        }
    }

    @MainActor
    func addToCart(productId: Int, token: String) async {
        addingToCart = true
        cartError = nil
        do {
            _ = try await APIClient.shared.addCartItem(CartItemAddRequest(productId: productId, quantity: 1), token: token)
            addedToCart = true
        } catch let e as APIError {
            cartError = e.errorDescription
        } catch {
            cartError = error.localizedDescription
        }
        addingToCart = false
    }

    @MainActor
    func toggleWishlist(productId: Int, token: String) async {
        wishlistLoading = true
        do {
            if inWishlist {
                try await APIClient.shared.removeWishlistItem(productId: productId, token: token)
                inWishlist = false
            } else {
                try await APIClient.shared.addWishlistItem(productId: productId, token: token)
                inWishlist = true
            }
        } catch { /* silent */ }
        wishlistLoading = false
    }

    @MainActor
    func submitReview(productId: Int, token: String) async {
        guard !reviewComment.isEmpty else { reviewError = "Comment cannot be empty."; return }
        guard reviewComment.count <= 100 else { reviewError = "Max 100 characters."; return }
        reviewSubmitting = true
        reviewError = nil
        do {
            let r = try await APIClient.shared.createReview(
                productId: productId,
                req: ReviewCreateRequest(rating: reviewRating, comment: reviewComment),
                token: token
            )
            reviews.insert(r, at: 0)
            reviewComment = ""
            reviewSuccess = true
        } catch let e as APIError {
            reviewError = e.errorDescription
        } catch {
            reviewError = error.localizedDescription
        }
        reviewSubmitting = false
    }
}

// MARK: - S6 ProductDetailView
struct ProductDetailView: View {
    let productId: Int
    @Environment(SessionStore.self) private var session
    @Environment(AppRouter.self) private var router
    @State private var vm = ProductDetailViewModel()
    @Binding var cartCount: Int
    var showAuth: () -> Void

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            if vm.isLoading {
                LoadingView()
            } else if let p = vm.product {
                content(p)
            } else if let err = vm.errorMsg {
                EmptyStateView(icon: "exclamationmark.circle", title: "Error", message: err,
                               buttonTitle: "Retry") { Task { await load() } }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .onChange(of: vm.addedToCart) { _, v in if v { cartCount += 1 } }
    }

    private func content(_ p: ProductDetail) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                // Cover
                HStack {
                    Spacer()
                    BookCoverView(title: p.title, coverUrl: p.coverUrl, width: 160, height: 220)
                    Spacer()
                }
                .padding(.vertical, Theme.Spacing.xl)

                // Info
                VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                    Text(p.title)
                        .font(Theme.Font.title1)
                        .foregroundStyle(Theme.Color.text)

                    if let tagline = p.tagline {
                        Text(tagline).font(Theme.Font.body).foregroundStyle(Theme.Color.muted)
                    }

                    // Authors
                    HStack(spacing: 4) {
                        ForEach(p.authors) { a in
                            Button(a.name) { router.push(.writerDetail(id: a.id)) }
                                .font(Theme.Font.caption)
                                .foregroundStyle(Theme.Color.accent)
                                .buttonStyle(.plain)
                        }
                    }

                    HStack(spacing: Theme.Spacing.md) {
                        RatingStars(rating: p.avgRating, count: p.ratingCount)
                        if let copies = p.copiesSold {
                            Text("\(copies) copies sold")
                                .font(Theme.Font.micro)
                                .foregroundStyle(Theme.Color.muted)
                        }
                    }

                    HStack {
                        PriceText(price: p.price, font: Theme.Font.title2)
                        Spacer()
                        Text(p.language).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                            .chipStyle()
                        Text(p.format.rawValue.capitalized).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                            .chipStyle()
                    }

                    Text(p.deliveryBy.deliveryDateFormatted)
                        .font(Theme.Font.caption)
                        .foregroundStyle(Theme.Color.success)
                }
                .padding(.horizontal, Theme.Spacing.lg)

                // Description
                if let desc = p.description, !desc.isEmpty {
                    VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                        Text("About This Book").font(Theme.Font.title3).foregroundStyle(Theme.Color.text)
                        Text(desc).font(Theme.Font.body).foregroundStyle(Theme.Color.muted)
                    }
                    .padding(Theme.Spacing.lg)
                }

                // Cart error
                if let err = vm.cartError {
                    ErrorBanner(message: err, retryTitle: "Dismiss") { vm.cartError = nil }
                        .padding(.top, Theme.Spacing.sm)
                }

                // About the writer
                if let auth = vm.author {
                    authorSection(auth)
                }

                // Reviews
                reviewsSection(p)

                // Related Reads carousel
                if !vm.related.isEmpty {
                    VStack(alignment: .leading, spacing: Theme.Spacing.md) {
                        SectionHeader(title: "Related Reads")
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: Theme.Spacing.md) {
                                ForEach(vm.related) { book in
                                    BookCard(book: book) { router.push(.productDetail(id: book.id)) }
                                }
                            }
                            .padding(.horizontal, Theme.Spacing.lg)
                        }
                    }
                    .padding(.top, Theme.Spacing.lg)
                }

                Spacer(minLength: 100) // space for sticky bar
            }
        }
        .safeAreaInset(edge: .bottom) { stickyBar(p) }
    }

    // Sticky bottom bar
    private func stickyBar(_ p: ProductDetail) -> some View {
        HStack(spacing: Theme.Spacing.md) {
            Button {
                guard let t = session.token else { showAuth(); return }
                if session.isGuest { showAuth(); return }
                Task { await vm.toggleWishlist(productId: p.id, token: t) }
            } label: {
                Image(systemName: vm.inWishlist ? "heart.fill" : "heart")
                    .font(.system(size: 22))
                    .foregroundStyle(vm.inWishlist ? Theme.Color.danger : Theme.Color.text)
                    .frame(width: 48, height: 48)
                    .background(Theme.Color.surface2)
                    .cornerRadius(Theme.Radius.md)
            }
            .buttonStyle(.plain)
            .disabled(vm.wishlistLoading)
            .accessibilityLabel(vm.inWishlist ? "Remove from wishlist" : "Add to wishlist")

            Button(vm.addedToCart ? "Added ✓" : "Add to Cart") {
                guard let t = session.token else { showAuth(); return }
                Task { await vm.addToCart(productId: p.id, token: t) }
            }
            .buttonStyle(PrimaryButtonStyle(isLoading: vm.addingToCart))
            .disabled(vm.addingToCart || !p.available)
        }
        .padding(Theme.Spacing.lg)
        .background(Theme.Color.surface.opacity(0.95))
    }

    // About the writer section
    private func authorSection(_ auth: AuthorDetail) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.md) {
            Text("About the Writer").font(Theme.Font.title3).foregroundStyle(Theme.Color.text)
            HStack(alignment: .top, spacing: Theme.Spacing.md) {
                BookCoverView(title: auth.name, coverUrl: auth.photoUrl, width: 60, height: 60, cornerRadius: Theme.Radius.full)
                VStack(alignment: .leading, spacing: 4) {
                    Button(auth.name) { router.push(.writerDetail(id: auth.id)) }
                        .font(Theme.Font.bodyMed).foregroundStyle(Theme.Color.accent).buttonStyle(.plain)
                    if let bio = auth.bio {
                        Text(bio).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted).lineLimit(3)
                    }
                }
            }
        }
        .padding(Theme.Spacing.lg)
    }

    // Reviews section
    private func reviewsSection(_ p: ProductDetail) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.md) {
            SectionHeader(title: "Reviews")

            // Write review
            if session.isGuest {
                GuestPromptBanner(message: "Sign in to write a review.", onSignIn: showAuth)
                    .padding(.horizontal, Theme.Spacing.lg)
            } else {
                writeReviewForm(p)
            }

            if vm.reviews.isEmpty {
                Text("No reviews yet.").font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
                    .padding(.horizontal, Theme.Spacing.lg)
            } else {
                ForEach(vm.reviews) { review in
                    reviewRow(review)
                }
                if vm.hasMoreReviews {
                    Button("Load more") { Task { await vm.loadMoreReviews(productId: p.id) } }
                        .buttonStyle(GhostButtonStyle())
                        .padding(.horizontal, Theme.Spacing.lg)
                }
            }
        }
        .padding(.top, Theme.Spacing.lg)
    }

    private func writeReviewForm(_ p: ProductDetail) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
            Text("Write a Review").font(Theme.Font.captionMed).foregroundStyle(Theme.Color.muted)
                .padding(.horizontal, Theme.Spacing.lg)
            HStack {
                RatingStars(rating: Double(vm.reviewRating), interactive: true,
                            onRate: { vm.reviewRating = $0 })
                Spacer()
                Text("\(vm.reviewComment.count)/100").font(Theme.Font.micro).foregroundStyle(Theme.Color.muted)
            }
            .padding(.horizontal, Theme.Spacing.lg)

            TextField("Share your thoughts… (max 100 chars)", text: $vm.reviewComment, axis: .vertical)
                .lineLimit(2...4)
                .padding(Theme.Spacing.md)
                .background(Theme.Color.surface2)
                .cornerRadius(Theme.Radius.sm)
                .foregroundStyle(Theme.Color.text)
                .padding(.horizontal, Theme.Spacing.lg)
                .onChange(of: vm.reviewComment) { _, v in
                    if v.count > 100 { vm.reviewComment = String(v.prefix(100)) }
                }

            if let err = vm.reviewError {
                Text(err).font(Theme.Font.micro).foregroundStyle(Theme.Color.danger)
                    .padding(.horizontal, Theme.Spacing.lg)
            }
            if vm.reviewSuccess {
                Text("Review submitted!").font(Theme.Font.micro).foregroundStyle(Theme.Color.success)
                    .padding(.horizontal, Theme.Spacing.lg)
            }

            Button("Submit") {
                guard let t = session.token else { return }
                Task { await vm.submitReview(productId: p.id, token: t) }
            }
            .buttonStyle(SecondaryButtonStyle())
            .padding(.horizontal, Theme.Spacing.lg)
            .disabled(vm.reviewSubmitting)
        }
    }

    private func reviewRow(_ r: Review) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xs) {
            HStack {
                Text(r.authorName).font(Theme.Font.captionMed).foregroundStyle(Theme.Color.text)
                Spacer()
                RatingStars(rating: Double(r.rating), compact: true)
            }
            Text(r.comment).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
        }
        .padding(Theme.Spacing.md)
        .cardStyle()
        .padding(.horizontal, Theme.Spacing.lg)
    }

    private func load() async {
        await vm.load(productId: productId, token: session.token)
    }
}

#Preview {
    NavigationStack {
        ProductDetailView(productId: 1, cartCount: .constant(0), showAuth: {})
            .environment(SessionStore())
            .environment(AppRouter())
    }
}
