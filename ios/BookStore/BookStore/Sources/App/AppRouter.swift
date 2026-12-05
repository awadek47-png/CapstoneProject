import SwiftUI
import Observation

// MARK: - AppRouter: navigation path state per tab
@Observable
final class AppRouter {
    var homePath    = NavigationPath()
    var browsePath  = NavigationPath()
    var wishPath    = NavigationPath()
    var ordersPath  = NavigationPath()
    var profilePath = NavigationPath()

    var selectedTab: Tab = .home
    var showAuthSheet = false   // triggers login/register modal

    enum Tab: Int { case home, browse, wishlist, orders, profile }

    func push(_ route: Route, to tab: Tab? = nil) {
        let t = tab ?? selectedTab
        switch t {
        case .home:    homePath.append(route)
        case .browse:  browsePath.append(route)
        case .wishlist: wishPath.append(route)
        case .orders:  ordersPath.append(route)
        case .profile: profilePath.append(route)
        }
    }

    func popToRoot(tab: Tab) {
        switch tab {
        case .home:    homePath.removeLast(homePath.count)
        case .browse:  browsePath.removeLast(browsePath.count)
        case .wishlist: wishPath.removeLast(wishPath.count)
        case .orders:  ordersPath.removeLast(ordersPath.count)
        case .profile: profilePath.removeLast(profilePath.count)
        }
    }

    func goToCart() {
        selectedTab = .home
        homePath.removeLast(homePath.count)
        homePath.append(Route.cart)
    }
}
