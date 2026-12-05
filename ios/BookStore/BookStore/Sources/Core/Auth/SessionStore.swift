import Foundation
import Observation

// MARK: - SessionStore  (global auth state, @Observable iOS 17)
// Owns the JWT token (Keychain-backed) and the current member profile.
// On first launch (or after logout) it auto-starts a guest session.

@Observable
final class SessionStore {
    var token: String? = nil
    var member: MemberProfile? = nil
    var isLoading = false
    var sessionError: String? = nil

    var isGuest: Bool { member?.isGuest ?? true }
    var isLoggedIn: Bool { token != nil }

    init() {
        // Restore persisted token synchronously
        if let saved = Keychain.loadToken() {
            self.token = saved
        }
    }

    // Call on app launch to ensure we always have a session
    func ensureSession() async {
        if token != nil { return }
        await startGuestSession()
    }

    @MainActor
    func startGuestSession() async {
        isLoading = true
        sessionError = nil
        do {
            let auth = try await APIClient.shared.guestSession()
            apply(auth)
        } catch {
            sessionError = error.localizedDescription
        }
        isLoading = false
    }

    @MainActor
    func login(email: String, password: String) async throws {
        isLoading = true
        defer { isLoading = false }
        let auth = try await APIClient.shared.login(LoginRequest(email: email, password: password))
        apply(auth)
    }

    @MainActor
    func register(email: String, password: String, firstName: String, lastName: String, phone: String?) async throws {
        isLoading = true
        defer { isLoading = false }
        let auth = try await APIClient.shared.register(
            RegisterRequest(email: email, password: password, firstName: firstName, lastName: lastName, phone: phone)
        )
        apply(auth)
    }

    @MainActor
    func logout() async {
        if let t = token {
            try? await APIClient.shared.logout(token: t)
        }
        clear()
        await startGuestSession()
    }

    // MARK: - 401 handling: re-auth as guest then propagate
    @MainActor
    func handleUnauthorized() async {
        clear()
        await startGuestSession()
    }

    private func apply(_ auth: AuthResponse) {
        token = auth.accessToken
        member = auth.member
        Keychain.saveToken(auth.accessToken)
    }

    private func clear() {
        token = nil
        member = nil
        Keychain.deleteToken()
    }
}
