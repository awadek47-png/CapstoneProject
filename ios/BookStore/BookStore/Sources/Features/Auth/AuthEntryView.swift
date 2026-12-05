import SwiftUI

// MARK: - S1: Login / Guest entry
struct AuthEntryView: View {
    @Environment(SessionStore.self) private var session
    var onDone: () -> Void

    @State private var mode: AuthMode = .entry
    @State private var email = ""
    @State private var password = ""
    @State private var firstName = ""
    @State private var lastName = ""
    @State private var phone = ""
    @State private var errorMsg: String? = nil
    @State private var isLoading = false

    enum AuthMode { case entry, login, register }

    var body: some View {
        ZStack {
            Theme.Color.bg.ignoresSafeArea()
            ScrollView {
                VStack(spacing: Theme.Spacing.xxl) {
                    Spacer(minLength: Theme.Spacing.xxxl)

                    // Brand header
                    VStack(spacing: Theme.Spacing.sm) {
                        Image(systemName: "books.vertical.fill")
                            .font(.system(size: 56))
                            .foregroundStyle(Theme.Color.accent)
                        Text("Book Worm")
                            .font(Theme.Font.display)
                            .foregroundStyle(Theme.Color.text)
                        Text("Your next great read awaits")
                            .font(Theme.Font.body)
                            .foregroundStyle(Theme.Color.muted)
                    }

                    // Error banner
                    if let err = errorMsg {
                        ErrorBanner(message: err, retryTitle: "Dismiss") { errorMsg = nil }
                    }

                    switch mode {
                    case .entry:
                        entryButtons
                    case .login:
                        loginForm
                    case .register:
                        registerForm
                    }
                }
                .padding(.horizontal, Theme.Spacing.xl)
            }
        }
    }

    // MARK: Entry buttons
    private var entryButtons: some View {
        VStack(spacing: Theme.Spacing.md) {
            Button("Login") { mode = .login }
                .buttonStyle(PrimaryButtonStyle())
            Button("Create Account") { mode = .register }
                .buttonStyle(SecondaryButtonStyle())
            Button("Continue as Guest") {
                Task { await continueAsGuest() }
            }
            .buttonStyle(GhostButtonStyle())
            .accessibilityLabel("Continue as guest user")
        }
    }

    // MARK: Login form
    private var loginForm: some View {
        VStack(spacing: Theme.Spacing.md) {
            Text("Login").font(Theme.Font.title1).foregroundStyle(Theme.Color.text)

            FormField(label: "Email", text: $email, placeholder: "demo@bookworm.test", keyboard: .emailAddress)
            FormField(label: "Password", text: $password, placeholder: "••••••••", isSecure: true)

            Button("Login") { Task { await doLogin() } }
                .buttonStyle(PrimaryButtonStyle(isLoading: isLoading))
                .disabled(isLoading)

            Button("Back") { mode = .entry; clearFields() }
                .buttonStyle(GhostButtonStyle())
        }
    }

    // MARK: Register form
    private var registerForm: some View {
        VStack(spacing: Theme.Spacing.md) {
            Text("Create Account").font(Theme.Font.title1).foregroundStyle(Theme.Color.text)

            HStack(spacing: Theme.Spacing.md) {
                FormField(label: "First Name", text: $firstName, placeholder: "Asha")
                FormField(label: "Last Name",  text: $lastName,  placeholder: "Rao")
            }
            FormField(label: "Email",    text: $email,    placeholder: "you@example.com",  keyboard: .emailAddress)
            FormField(label: "Password", text: $password, placeholder: "Min 8 characters", isSecure: true)
            FormField(label: "Phone (optional)", text: $phone, placeholder: "9876543210", keyboard: .phonePad)

            Button("Create Account") { Task { await doRegister() } }
                .buttonStyle(PrimaryButtonStyle(isLoading: isLoading))
                .disabled(isLoading)

            Button("Back") { mode = .entry; clearFields() }
                .buttonStyle(GhostButtonStyle())
        }
    }

    // MARK: Actions
    private func continueAsGuest() async {
        isLoading = true
        defer { isLoading = false }
        await session.startGuestSession()
        onDone()
    }

    private func doLogin() async {
        guard !email.isEmpty, !password.isEmpty else {
            errorMsg = "Please enter email and password."
            return
        }
        isLoading = true
        defer { isLoading = false }
        do {
            try await session.login(email: email, password: password)
            onDone()
        } catch let err as APIError {
            errorMsg = err.errorDescription
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    private func doRegister() async {
        guard !firstName.isEmpty, !lastName.isEmpty, !email.isEmpty, !password.isEmpty else {
            errorMsg = "Please fill in all required fields."
            return
        }
        isLoading = true
        defer { isLoading = false }
        do {
            try await session.register(email: email, password: password,
                                       firstName: firstName, lastName: lastName,
                                       phone: phone.isEmpty ? nil : phone)
            onDone()
        } catch let err as APIError {
            errorMsg = err.errorDescription
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    private func clearFields() {
        email = ""; password = ""; firstName = ""; lastName = ""; phone = ""; errorMsg = nil
    }
}

#Preview {
    AuthEntryView(onDone: {})
        .environment(SessionStore())
}
