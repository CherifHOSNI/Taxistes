import SwiftUI
import UIKit

/// Design tokens from `mockups/_shared/tokens.md`, with dark-mode counterparts.
/// Nonisolated: SwiftUI resolves dynamic colours on its render thread, not only on the main actor.
nonisolated enum Theme {
    static let primary = Color(hex: 0xFFC727)
    static let onPrimary = Color(hex: 0x1B1F2A)
    static let ink = dynamic(light: 0x1B1F2A, dark: 0xF5F6F8)
    /// About 7:1 on `background`: Xcode's audit refuses small text below that, even above WCAG's 4.5:1.
    static let secondary = dynamic(light: 0x4B5563, dark: 0x9CA3AF)
    static let background = dynamic(light: 0xF5F6F8, dark: 0x0F1218)
    static let surface = dynamic(light: 0xFFFFFF, dark: 0x1B1F2A)
    static let border = dynamic(light: 0xE5E7EB, dark: 0x2D3340)
    static let success = Color(hex: 0x16A34A)
    static let warning = Color(hex: 0xD97706)
    static let error = Color(hex: 0xDC2626)
    /// Red text on the page background: `error` gives 4.47:1 there, below the audit's threshold.
    static let errorText = dynamic(light: 0xB91C1C, dark: 0xF87171)
    /// Praise for a good taxi.
    static let good = dynamic(light: 0x0369A1, dark: 0x38BDF8)

    static let severityHex: [Int: UInt32] = [1: 0x22C55E, 2: 0x84CC16, 3: 0xF59E0B, 4: 0xF97316, 5: 0xDC2626]

    static func severity(_ level: Int) -> Color {
        Color(hex: severityHex[min(max(level, 1), 5)]!)
    }

    static func severityUIColor(_ level: Int) -> UIColor {
        UIColor(hex: severityHex[min(max(level, 1), 5)]!)
    }

    static func status(_ status: ReportStatus) -> Color {
        switch status {
        case .published: success
        case .pending: warning
        case .hidden, .removed: error
        case .withdrawn, .unknown: secondary
        }
    }

    static let cardRadius: CGFloat = 12
    static let controlRadius: CGFloat = 10
    static let gutter: CGFloat = 20

    private static func dynamic(light: UInt32, dark: UInt32) -> Color {
        Color(UIColor { @Sendable traits in traits.userInterfaceStyle == .dark ? UIColor(hex: dark) : UIColor(hex: light) })
    }
}

nonisolated extension UIColor {
    convenience init(hex: UInt32, alpha: CGFloat = 1) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
                  blue: CGFloat(hex & 0xFF) / 255, alpha: alpha)
    }
}

nonisolated extension Color {
    init(hex: UInt32) {
        self.init(uiColor: UIColor(hex: hex))
    }
}
