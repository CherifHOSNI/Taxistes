import Foundation
import Observation

/// What the user looked up.
nonisolated struct TaxiQuery: Codable, Hashable, Sendable {
    var plate: String?
    var number: String?
    var governorate: String?
}

/// The last taxi lookups, kept on this phone only so they can be viewed offline (plan §9.12).
@Observable
final class TaxiHistory {
    nonisolated struct Entry: Codable, Identifiable, Sendable {
        var query: TaxiQuery
        var matches: [TaxiSummary]
        var fetchedAt: Date
        var id: TaxiQuery { query }
    }

    private(set) var entries: [Entry] = []

    @ObservationIgnored private let file: URL
    static let limit = 10

    init(file: URL = URL.applicationSupportDirectory.appending(path: "taxi-history.json")) {
        self.file = file
        if let data = try? Data(contentsOf: file), let saved = try? JSONCoding.decoder().decode([Entry].self, from: data) {
            entries = saved
        }
    }

    func entry(for query: TaxiQuery) -> Entry? {
        entries.first { $0.query == query }
    }

    func record(_ query: TaxiQuery, _ matches: [TaxiSummary]) {
        entries.removeAll { $0.query == query }
        entries.insert(Entry(query: query, matches: matches, fetchedAt: .now), at: 0)
        entries = Array(entries.prefix(Self.limit))
        save()
    }

    func clear() {
        entries = []
        save()
    }

    private func save() {
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? JSONCoding.encoder().encode(entries).write(to: file, options: .atomic)
    }
}
