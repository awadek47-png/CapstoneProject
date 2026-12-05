import SwiftUI

// MARK: - BookCoverView
// Shows AsyncImage when coverUrl is non-nil; otherwise draws a placeholder
// (book icon on a colour derived from the title hash).
struct BookCoverView: View {
    let title: String
    let coverUrl: String?
    var width: CGFloat = 90
    var height: CGFloat = 130
    var cornerRadius: CGFloat = Theme.Radius.sm

    var body: some View {
        Group {
            if let urlStr = coverUrl, let url = URL(string: urlStr) {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let img):
                        img.resizable().scaledToFill()
                    default:
                        placeholder
                    }
                }
            } else {
                placeholder
            }
        }
        .frame(width: width, height: height)
        .clipped()
        .cornerRadius(cornerRadius)
    }

    private var placeholder: some View {
        ZStack {
            Theme.placeholderColor(for: title)
            VStack(spacing: 4) {
                Image(systemName: "book.closed.fill")
                    .font(.system(size: width * 0.3))
                    .foregroundStyle(.white.opacity(0.9))
                Text(title.prefix(1))
                    .font(.system(size: width * 0.22, weight: .bold))
                    .foregroundStyle(.white.opacity(0.7))
            }
        }
    }
}

// MARK: - BookCard (horizontal carousel card, ~140 × 220)
struct BookCard: View {
    let book: ProductSummary
    var onTap: () -> Void = {}

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                BookCoverView(title: book.title, coverUrl: book.coverUrl, width: 120, height: 160)

                VStack(alignment: .leading, spacing: Theme.Spacing.xs) {
                    Text(book.title)
                        .font(Theme.Font.captionMed)
                        .foregroundStyle(Theme.Color.text)
                        .lineLimit(2)

                    if let author = book.authors.first {
                        Text(author.name)
                            .font(Theme.Font.micro)
                            .foregroundStyle(Theme.Color.muted)
                    }

                    PriceText(price: book.price)
                        .font(Theme.Font.captionMed)

                    RatingStars(rating: book.avgRating, count: book.ratingCount, compact: true)
                }
                .padding(.horizontal, 4)
            }
        }
        .buttonStyle(.plain)
        .frame(width: 128)
    }
}

// MARK: - BookRow (full-width list row)
struct BookRow: View {
    let book: ProductSummary
    var onAuthorTap: ((AuthorRef) -> Void)? = nil
    var onCategoryTap: ((CategoryRef) -> Void)? = nil
    var onTap: () -> Void = {}

    var body: some View {
        Button(action: onTap) {
            HStack(alignment: .top, spacing: Theme.Spacing.md) {
                BookCoverView(title: book.title, coverUrl: book.coverUrl, width: 72, height: 100)

                VStack(alignment: .leading, spacing: Theme.Spacing.xs) {
                    Text(book.title)
                        .font(Theme.Font.title3)
                        .foregroundStyle(Theme.Color.text)
                        .lineLimit(2)

                    // Author links
                    if !book.authors.isEmpty {
                        HStack(spacing: 4) {
                            ForEach(book.authors) { a in
                                Button(a.name) { onAuthorTap?(a) }
                                    .font(Theme.Font.caption)
                                    .foregroundStyle(Theme.Color.accent)
                                    .buttonStyle(.plain)
                            }
                        }
                    }

                    if let desc = book.shortDescription {
                        Text(desc)
                            .font(Theme.Font.caption)
                            .foregroundStyle(Theme.Color.muted)
                            .lineLimit(2)
                    }

                    // Format + category chips
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: Theme.Spacing.xs) {
                            Text(book.format.rawValue.capitalized)
                                .chipStyle()
                            ForEach(book.categories.prefix(2)) { c in
                                Button(c.name) { onCategoryTap?(c) }
                                    .chipStyle()
                                    .buttonStyle(.plain)
                            }
                        }
                    }

                    HStack {
                        PriceText(price: book.price)
                        Spacer()
                        RatingStars(rating: book.avgRating, count: book.ratingCount, compact: true)
                    }

                    Text(book.deliveryBy.deliveryDateFormatted)
                        .font(Theme.Font.micro)
                        .foregroundStyle(Theme.Color.success)
                }
            }
            .padding(Theme.Spacing.md)
        }
        .buttonStyle(.plain)
        .cardStyle()
    }
}

// MARK: - PriceText
struct PriceText: View {
    let price: Double
    var font: Font = Theme.Font.bodyMed

    var body: some View {
        Text(price.inr)
            .font(font)
            .foregroundStyle(Theme.Color.text)
    }
}

// MARK: - RatingStars (display-only + interactive input)
struct RatingStars: View {
    let rating: Double
    var count: Int = 0
    var compact: Bool = false
    var interactive: Bool = false
    var onRate: ((Int) -> Void)? = nil

    var body: some View {
        HStack(spacing: 2) {
            ForEach(1...5, id: \.self) { i in
                let filled = Double(i) <= rating
                let half   = !filled && Double(i) - 0.5 <= rating
                Image(systemName: filled ? "star.fill" : (half ? "star.leadinghalf.filled" : "star"))
                    .font(.system(size: compact ? 10 : 14))
                    .foregroundStyle(filled || half ? Theme.Color.warning : Theme.Color.muted)
                    .onTapGesture { if interactive { onRate?(i) } }
            }
            if !compact && count > 0 {
                Text("(\(count))")
                    .font(Theme.Font.micro)
                    .foregroundStyle(Theme.Color.muted)
            }
        }
    }
}

// MARK: - CategoryChipsBar
struct CategoryChipsBar: View {
    let categories: [Category]
    @Binding var selected: Int?

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: Theme.Spacing.sm) {
                Button("All") { selected = nil }
                    .chipStyle(isSelected: selected == nil)
                    .buttonStyle(.plain)
                ForEach(categories) { c in
                    Button(c.name) { selected = c.id }
                        .chipStyle(isSelected: selected == c.id)
                        .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, Theme.Spacing.lg)
        }
        .accessibilityLabel("Category filter")
    }
}

// MARK: - SearchField
struct SearchField: View {
    @Binding var text: String
    var placeholder = "Search books, authors…"
    var onSubmit: () -> Void = {}

    var body: some View {
        HStack(spacing: Theme.Spacing.sm) {
            Image(systemName: "magnifyingglass")
                .foregroundStyle(Theme.Color.muted)
            TextField(placeholder, text: $text)
                .foregroundStyle(Theme.Color.text)
                .submitLabel(.search)
                .onSubmit(onSubmit)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
            if !text.isEmpty {
                Button { text = "" } label: {
                    Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.Color.muted)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(Theme.Spacing.md)
        .background(Theme.Color.surface2)
        .cornerRadius(Theme.Radius.full)
    }
}

// MARK: - SectionHeader
struct SectionHeader: View {
    let title: String
    var actionTitle: String? = nil
    var action: (() -> Void)? = nil

    var body: some View {
        HStack {
            Text(title)
                .font(Theme.Font.title2)
                .foregroundStyle(Theme.Color.text)
            Spacer()
            if let at = actionTitle, let act = action {
                Button(at, action: act)
                    .buttonStyle(GhostButtonStyle())
            }
        }
        .padding(.horizontal, Theme.Spacing.lg)
    }
}

// MARK: - QuantityStepper
struct QuantityStepper: View {
    @Binding var quantity: Int
    var min = 1
    var max = 99

    var body: some View {
        HStack(spacing: 0) {
            Button { if quantity > min { quantity -= 1 } } label: {
                Image(systemName: "minus")
                    .frame(width: 32, height: 32)
                    .foregroundStyle(quantity > min ? Theme.Color.text : Theme.Color.muted)
            }
            .buttonStyle(.plain)

            Text("\(quantity)")
                .font(Theme.Font.bodyMed)
                .foregroundStyle(Theme.Color.text)
                .frame(minWidth: 32)

            Button { if quantity < max { quantity += 1 } } label: {
                Image(systemName: "plus")
                    .frame(width: 32, height: 32)
                    .foregroundStyle(quantity < max ? Theme.Color.text : Theme.Color.muted)
            }
            .buttonStyle(.plain)
        }
        .background(Theme.Color.surface2)
        .cornerRadius(Theme.Radius.sm)
    }
}

// MARK: - CartBadgeButton
struct CartBadgeButton: View {
    var itemCount: Int = 0
    var action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack(alignment: .topTrailing) {
                Image(systemName: "cart")
                    .font(.system(size: 20))
                    .foregroundStyle(Theme.Color.text)
                if itemCount > 0 {
                    Text("\(min(itemCount, 99))")
                        .font(Theme.Font.micro)
                        .foregroundStyle(.white)
                        .padding(3)
                        .background(Theme.Color.danger)
                        .clipShape(Circle())
                        .offset(x: 8, y: -6)
                }
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Cart, \(itemCount) items")
    }
}

// MARK: - EmptyStateView
struct EmptyStateView: View {
    let icon: String
    let title: String
    var message: String? = nil
    var buttonTitle: String? = nil
    var action: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: Theme.Spacing.xl) {
            Spacer()
            Image(systemName: icon)
                .font(.system(size: 56))
                .foregroundStyle(Theme.Color.muted)
            Text(title)
                .font(Theme.Font.title2)
                .foregroundStyle(Theme.Color.text)
                .multilineTextAlignment(.center)
            if let msg = message {
                Text(msg)
                    .font(Theme.Font.body)
                    .foregroundStyle(Theme.Color.muted)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, Theme.Spacing.xxxl)
            }
            if let btn = buttonTitle, let act = action {
                Button(btn, action: act)
                    .buttonStyle(PrimaryButtonStyle())
                    .padding(.horizontal, Theme.Spacing.xxxl)
            }
            Spacer()
        }
        .frame(maxWidth: .infinity)
    }
}

// MARK: - LoadingView
struct LoadingView: View {
    var message = "Loading…"
    var body: some View {
        VStack(spacing: Theme.Spacing.lg) {
            ProgressView()
                .tint(Theme.Color.accent)
                .scaleEffect(1.5)
            Text(message)
                .font(Theme.Font.caption)
                .foregroundStyle(Theme.Color.muted)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Theme.Color.bg)
    }
}

// MARK: - ErrorBanner
struct ErrorBanner: View {
    let message: String
    var retryTitle = "Retry"
    var onRetry: (() -> Void)? = nil
    var onDismiss: (() -> Void)? = nil

    var body: some View {
        HStack(spacing: Theme.Spacing.md) {
            Image(systemName: "exclamationmark.triangle.fill")
                .foregroundStyle(Theme.Color.warning)
            Text(message)
                .font(Theme.Font.caption)
                .foregroundStyle(Theme.Color.text)
                .lineLimit(2)
            Spacer()
            if let retry = onRetry {
                Button(retryTitle, action: retry)
                    .font(Theme.Font.captionMed)
                    .foregroundStyle(Theme.Color.accent)
            }
            if let dismiss = onDismiss {
                Button { dismiss() } label: {
                    Image(systemName: "xmark")
                        .foregroundStyle(Theme.Color.muted)
                }
            }
        }
        .padding(Theme.Spacing.md)
        .background(Theme.Color.surface2)
        .cornerRadius(Theme.Radius.sm)
        .padding(.horizontal, Theme.Spacing.lg)
    }
}

// MARK: - FormField
struct FormField: View {
    let label: String
    @Binding var text: String
    var placeholder = ""
    var keyboard: UIKeyboardType = .default
    var isSecure = false
    var error: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xs) {
            Text(label)
                .font(Theme.Font.caption)
                .foregroundStyle(Theme.Color.muted)
            Group {
                if isSecure {
                    SecureField(placeholder, text: $text)
                } else {
                    TextField(placeholder, text: $text)
                        .keyboardType(keyboard)
                }
            }
            .padding(Theme.Spacing.md)
            .background(Theme.Color.surface2)
            .cornerRadius(Theme.Radius.sm)
            .foregroundStyle(Theme.Color.text)
            .overlay(
                RoundedRectangle(cornerRadius: Theme.Radius.sm)
                    .stroke(error != nil ? Theme.Color.danger : Theme.Color.border, lineWidth: 1)
            )
            if let err = error {
                Text(err)
                    .font(Theme.Font.micro)
                    .foregroundStyle(Theme.Color.danger)
            }
        }
    }
}

// MARK: - PriceSummaryView
struct PriceSummaryView: View {
    let summary: CartSummary

    var body: some View {
        VStack(spacing: Theme.Spacing.sm) {
            row("Price (\(summary.itemCount) items)", value: summary.subtotal.inr)
            row("Tax (\(String(format: "%.0f", summary.taxRatePct))%)", value: summary.taxAmount.inr)
            row("Delivery", value: "FREE", valueColor: Theme.Color.success)
            if summary.couponDiscount > 0 {
                row("Discount (\(summary.couponCode ?? ""))",
                    value: "−\(summary.couponDiscount.inr)",
                    valueColor: Theme.Color.success)
            }
            Divider().background(Theme.Color.border)
            HStack {
                Text("Total Amount")
                    .font(Theme.Font.title3)
                    .foregroundStyle(Theme.Color.text)
                Spacer()
                Text(summary.totalAmount.inr)
                    .font(Theme.Font.title3)
                    .foregroundStyle(Theme.Color.text)
            }
            Text(summary.deliveryBy.deliveryDateFormatted)
                .font(Theme.Font.micro)
                .foregroundStyle(Theme.Color.success)
                .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .padding(Theme.Spacing.lg)
        .cardStyle()
    }

    private func row(_ label: String, value: String, valueColor: Color = Theme.Color.muted) -> some View {
        HStack {
            Text(label).font(Theme.Font.caption).foregroundStyle(Theme.Color.muted)
            Spacer()
            Text(value).font(Theme.Font.caption).foregroundStyle(valueColor)
        }
    }
}

// MARK: - GuestPromptBanner (shown when GUEST_NOT_ALLOWED)
struct GuestPromptBanner: View {
    var message = "Sign in to use this feature."
    var onSignIn: () -> Void

    var body: some View {
        HStack {
            Image(systemName: "person.crop.circle.badge.exclamationmark")
                .foregroundStyle(Theme.Color.warning)
            Text(message)
                .font(Theme.Font.caption)
                .foregroundStyle(Theme.Color.text)
            Spacer()
            Button("Sign In", action: onSignIn)
                .font(Theme.Font.captionMed)
                .foregroundStyle(Theme.Color.accent)
        }
        .padding(Theme.Spacing.md)
        .background(Theme.Color.surface2)
        .cornerRadius(Theme.Radius.sm)
        .padding(.horizontal, Theme.Spacing.lg)
    }
}
