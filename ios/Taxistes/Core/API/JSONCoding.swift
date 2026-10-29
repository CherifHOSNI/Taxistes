import Foundation

/// JSON settings shared by every API call. The backend writes `Instant`s as ISO-8601 with 0 to 9
/// fractional digits, which neither built-in strategy accepts on its own.
nonisolated enum JSONCoding {
    static func decoder() -> JSONDecoder {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let container = try decoder.singleValueContainer()
            let raw = try container.decode(String.self)
            guard let date = parseInstant(raw) else {
                throw DecodingError.dataCorruptedError(in: container, debugDescription: "Not an ISO-8601 instant: \(raw)")
            }
            return date
        }
        return decoder
    }

    static func encoder() -> JSONEncoder {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .custom { date, encoder in
            var container = encoder.singleValueContainer()
            try container.encode(formatInstant(date))
        }
        encoder.outputFormatting = [.sortedKeys]
        return encoder
    }

    /// `2026-10-29T10:15:30Z`, `…30.1Z`, `…30.123456789Z` or with a `+01:00` offset.
    static func parseInstant(_ raw: String) -> Date? {
        var base = raw
        var fraction = 0.0
        if let dot = raw.firstIndex(of: ".") {
            let digitsEnd = raw[raw.index(after: dot)...].firstIndex { !$0.isNumber } ?? raw.endIndex
            fraction = Double("0" + raw[dot..<digitsEnd]) ?? 0
            base = String(raw[..<dot] + raw[digitsEnd...])
        }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.date(from: base).map { $0.addingTimeInterval(fraction) }
    }

    static func formatInstant(_ date: Date) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter.string(from: date)
    }
}
