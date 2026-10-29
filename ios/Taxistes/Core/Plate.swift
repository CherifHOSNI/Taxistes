import Foundation

/// Tunisian plates: `123 تونس 4567`, entered as a series (≤ 3 digits) and a number (≤ 4 digits).
/// The canonical form matches the server's `PlateNormalizer` (`123TU4567`).
nonisolated enum Plate {
    static func asciiDigits(_ text: String) -> String {
        String(text.unicodeScalars.map { scalar -> Character in
            switch scalar.value {
            case 0x0660...0x0669: Character(UnicodeScalar(scalar.value - 0x0660 + 48)!) // Arabic-Indic
            case 0x06F0...0x06F9: Character(UnicodeScalar(scalar.value - 0x06F0 + 48)!) // Extended Arabic-Indic
            default: Character(scalar)
            }
        })
    }

    static func digitsOnly(_ text: String, max: Int) -> String {
        String(asciiDigits(text).filter(\.isASCII).filter(\.isNumber).prefix(max))
    }

    static func normalize(_ raw: String) -> String? {
        let s = asciiDigits(raw).replacingOccurrences(of: "تونس", with: "TU").uppercased()
            .filter { $0.isASCII && ($0.isLetter || $0.isNumber) }
        return (3...16).contains(s.count) ? s : nil
    }

    static func normalizeNumber(_ raw: String) -> String? {
        var s = asciiDigits(raw).filter { $0.isASCII && $0.isNumber }
        while s.count > 1, s.hasPrefix("0") { s.removeFirst() }
        return (1...6).contains(s.count) ? s : nil
    }

    /// The value sent to the API for the two plate fields.
    static func compose(series: String, number: String) -> String? {
        let series = digitsOnly(series, max: 3), number = digitsOnly(number, max: 4)
        guard !series.isEmpty, !number.isEmpty else { return nil }
        return "\(series) TU \(number)"
    }

    /// `123TU4567` → `123 TU 4567`; anything else is shown as stored.
    static func display(_ plate: String) -> String {
        let parts = plate.split(separator: "TU", maxSplits: 1, omittingEmptySubsequences: false)
        guard parts.count == 2, !parts[0].isEmpty, !parts[1].isEmpty,
              parts.allSatisfy({ $0.allSatisfy(\.isNumber) }) else { return plate }
        return "\(parts[0]) TU \(parts[1])"
    }
}
