import SwiftUI

// MARK: - Design System Tokens (maps CSS/Tailwind → SwiftUI)
// Colors follow the dark "Book Worm" brand palette
enum Theme {

    // MARK: Colors
    enum Color {
        static let bg        = SwiftUI.Color(hex: "#161616")
        static let surface   = SwiftUI.Color(hex: "#262626")
        static let surface2  = SwiftUI.Color(hex: "#393939")
        static let border    = SwiftUI.Color(hex: "#525252")
        static let text      = SwiftUI.Color(hex: "#F4F4F4")
        static let muted     = SwiftUI.Color(hex: "#A8A8A8")
        static let accent    = SwiftUI.Color(hex: "#4589FF")
        static let accentDark = SwiftUI.Color(hex: "#0F62FE")
        static let success   = SwiftUI.Color(hex: "#42BE65")
        static let danger    = SwiftUI.Color(hex: "#FA4D56")
        static let warning   = SwiftUI.Color(hex: "#F1C21B")
        static let onAccent  = SwiftUI.Color.white
    }

    // MARK: Typography scale
    enum Font {
        static let display   = SwiftUI.Font.system(size: 28, weight: .bold)
        static let title1    = SwiftUI.Font.system(size: 22, weight: .bold)
        static let title2    = SwiftUI.Font.system(size: 18, weight: .semibold)
        static let title3    = SwiftUI.Font.system(size: 16, weight: .semibold)
        static let body      = SwiftUI.Font.system(size: 15, weight: .regular)
        static let bodyMed   = SwiftUI.Font.system(size: 15, weight: .medium)
        static let caption   = SwiftUI.Font.system(size: 13, weight: .regular)
        static let captionMed = SwiftUI.Font.system(size: 13, weight: .medium)
        static let micro     = SwiftUI.Font.system(size: 11, weight: .regular)
    }

    // MARK: Spacing (pt)
    enum Spacing {
        static let xs:  CGFloat = 4
        static let sm:  CGFloat = 8
        static let md:  CGFloat = 12
        static let lg:  CGFloat = 16
        static let xl:  CGFloat = 20
        static let xxl: CGFloat = 24
        static let xxxl: CGFloat = 32
    }

    // MARK: Radii
    enum Radius {
        static let sm:  CGFloat = 6
        static let md:  CGFloat = 10
        static let lg:  CGFloat = 14
        static let xl:  CGFloat = 20
        static let full: CGFloat = 999
    }

    // MARK: Cover placeholder colour derived from title
    static func placeholderColor(for title: String) -> SwiftUI.Color {
        let palette: [SwiftUI.Color] = [
            SwiftUI.Color(hex: "#6929C4"),
            SwiftUI.Color(hex: "#1192E8"),
            SwiftUI.Color(hex: "#005D5D"),
            SwiftUI.Color(hex: "#9F1853"),
            SwiftUI.Color(hex: "#FA4D56"),
            SwiftUI.Color(hex: "#570408"),
            SwiftUI.Color(hex: "#198038"),
            SwiftUI.Color(hex: "#002D9C"),
            SwiftUI.Color(hex: "#EE538B"),
            SwiftUI.Color(hex: "#B28600"),
            SwiftUI.Color(hex: "#009D9A"),
            SwiftUI.Color(hex: "#012749"),
        ]
        let idx = abs(title.hashValue) % palette.count
        return palette[idx]
    }
}

// MARK: - Hex colour init
extension SwiftUI.Color {
    init(hex: String) {
        let h = hex.trimmingCharacters(in: .init(charactersIn: "#"))
        let scanner = Scanner(string: h)
        var rgb: UInt64 = 0
        scanner.scanHexInt64(&rgb)
        let r = Double((rgb >> 16) & 0xFF) / 255
        let g = Double((rgb >>  8) & 0xFF) / 255
        let b = Double( rgb        & 0xFF) / 255
        self.init(red: r, green: g, blue: b)
    }
}

// MARK: - INR formatter
extension Double {
    var inr: String {
        let f = NumberFormatter()
        f.numberStyle = .currency
        f.currencyCode = "INR"
        f.currencySymbol = "₹"
        f.minimumFractionDigits = 2
        f.maximumFractionDigits = 2
        f.locale = Locale(identifier: "en_IN")
        return f.string(from: NSNumber(value: self)) ?? "₹\(String(format: "%.2f", self))"
    }
}

// MARK: - Date formatter (ISO → "Delivery by Mon, 20 Jan")
extension String {
    var deliveryDateFormatted: String {
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withFullDate]
        guard let d = iso.date(from: self) else { return self }
        let f = DateFormatter()
        f.dateFormat = "EEE, d MMM"
        return "Delivery by \(f.string(from: d))"
    }
}
