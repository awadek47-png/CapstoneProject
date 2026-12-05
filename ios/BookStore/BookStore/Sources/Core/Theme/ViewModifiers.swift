import SwiftUI

// MARK: - Card modifier (surface background, rounded, border)
struct CardModifier: ViewModifier {
    func body(content: Content) -> some View {
        content
            .background(Theme.Color.surface)
            .cornerRadius(Theme.Radius.md)
            .overlay(
                RoundedRectangle(cornerRadius: Theme.Radius.md)
                    .stroke(Theme.Color.border.opacity(0.5), lineWidth: 1)
            )
    }
}

// MARK: - Section header modifier
struct SectionHeaderModifier: ViewModifier {
    func body(content: Content) -> some View {
        content
            .font(Theme.Font.title2)
            .foregroundStyle(Theme.Color.text)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, Theme.Spacing.lg)
    }
}

extension View {
    func cardStyle() -> some View { modifier(CardModifier()) }
    func sectionHeader() -> some View { modifier(SectionHeaderModifier()) }
}

// MARK: - Primary ButtonStyle
struct PrimaryButtonStyle: ButtonStyle {
    var isLoading = false
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: Theme.Spacing.sm) {
            if isLoading { ProgressView().tint(Theme.Color.onAccent) }
            configuration.label
        }
        .font(Theme.Font.bodyMed)
        .foregroundStyle(Theme.Color.onAccent)
        .frame(maxWidth: .infinity)
        .padding(.vertical, Theme.Spacing.md)
        .background(isLoading ? Theme.Color.accentDark : (configuration.isPressed ? Theme.Color.accentDark : Theme.Color.accent))
        .cornerRadius(Theme.Radius.md)
        .animation(.easeInOut(duration: 0.15), value: configuration.isPressed)
    }
}

// MARK: - Secondary ButtonStyle
struct SecondaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Theme.Font.bodyMed)
            .foregroundStyle(Theme.Color.accent)
            .frame(maxWidth: .infinity)
            .padding(.vertical, Theme.Spacing.md)
            .background(Theme.Color.surface2)
            .cornerRadius(Theme.Radius.md)
            .overlay(
                RoundedRectangle(cornerRadius: Theme.Radius.md)
                    .stroke(Theme.Color.accent.opacity(0.5), lineWidth: 1)
            )
            .opacity(configuration.isPressed ? 0.8 : 1)
    }
}

// MARK: - Ghost ButtonStyle (text only, no bg)
struct GhostButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Theme.Font.bodyMed)
            .foregroundStyle(Theme.Color.accent)
            .opacity(configuration.isPressed ? 0.6 : 1)
    }
}

// MARK: - Chip style
struct ChipModifier: ViewModifier {
    var isSelected: Bool
    func body(content: Content) -> some View {
        content
            .font(Theme.Font.captionMed)
            .foregroundStyle(isSelected ? Theme.Color.onAccent : Theme.Color.text)
            .padding(.horizontal, Theme.Spacing.md)
            .padding(.vertical, Theme.Spacing.xs + 2)
            .background(isSelected ? Theme.Color.accent : Theme.Color.surface2)
            .cornerRadius(Theme.Radius.full)
    }
}

extension View {
    func chipStyle(isSelected: Bool = false) -> some View {
        modifier(ChipModifier(isSelected: isSelected))
    }
}

// MARK: - Form field style (labelled)
struct FormFieldStyle: ViewModifier {
    let label: String
    var errorMessage: String? = nil

    func body(content: Content) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xs) {
            Text(label)
                .font(Theme.Font.caption)
                .foregroundStyle(Theme.Color.muted)
            content
                .padding(Theme.Spacing.md)
                .background(Theme.Color.surface2)
                .cornerRadius(Theme.Radius.sm)
                .overlay(
                    RoundedRectangle(cornerRadius: Theme.Radius.sm)
                        .stroke(errorMessage != nil ? Theme.Color.danger : Theme.Color.border, lineWidth: 1)
                )
            if let err = errorMessage {
                Text(err)
                    .font(Theme.Font.micro)
                    .foregroundStyle(Theme.Color.danger)
            }
        }
    }
}

extension View {
    func formField(label: String, error: String? = nil) -> some View {
        modifier(FormFieldStyle(label: label, errorMessage: error))
    }
}
