import Foundation
import Observation

/// The gazetteer: a copy shipped with the app (`api/gazetteer-bundle.json`, so AREA mode works offline
/// from the first launch), replaced by a newer one downloaded with its ETag and kept in Application Support.
@Observable
final class GazetteerStore {
    private(set) var gazetteer: Gazetteer?
    private(set) var isRefreshing = false

    @ObservationIgnored private let api: APIClient
    @ObservationIgnored private let directory: URL
    @ObservationIgnored private let shipped: URL?

    init(api: APIClient, directory: URL = URL.applicationSupportDirectory.appending(path: "gazetteer"),
         shipped: URL? = Bundle.main.url(forResource: "gazetteer-bundle", withExtension: "json")) {
        self.api = api
        self.directory = directory
        self.shipped = shipped
    }

    private var bundleFile: URL { directory.appending(path: "bundle.json") }

    /// Loads the downloaded copy, else the shipped one, then asks the server whether there is a newer one.
    func start() async {
        if gazetteer == nil {
            gazetteer = await Self.decode(contentsOf: bundleFile)
        }
        if gazetteer == nil, let shipped {
            gazetteer = await Self.decode(contentsOf: shipped)
        }
        await refresh()
    }

    func refresh() async {
        guard !isRefreshing else { return }
        isRefreshing = true
        defer { isRefreshing = false }
        // The server's ETag is the data version, so the shipped copy can be revalidated too.
        let etag = gazetteer.map { "\"\($0.version)\"" }
        guard let fresh = try? await api.areaBundle(etag: etag) else { return } // 304 or offline: keep what we have
        guard let decoded = await Self.decode(fresh.data) else { return }
        gazetteer = decoded
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        try? fresh.data.write(to: bundleFile, options: .atomic)
    }

    /// Decoding ~2.5 MB of polygons takes a moment: keep it off the main actor.
    private nonisolated static func decode(_ data: Data) async -> Gazetteer? {
        await Task.detached(priority: .utility) { try? Gazetteer(data: data) }.value
    }

    private nonisolated static func decode(contentsOf url: URL) async -> Gazetteer? {
        await Task.detached(priority: .utility) {
            guard let data = try? Data(contentsOf: url) else { return nil }
            return try? Gazetteer(data: data)
        }.value
    }
}
