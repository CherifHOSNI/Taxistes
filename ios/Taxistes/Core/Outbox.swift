import Foundation
import Network
import Observation

/// Reports that could not be sent for lack of network, kept on the phone and sent as soon as the
/// network is back (mockup 13). Only connectivity failures are queued: a validation error or a 429
/// is shown to the user instead. The attestation header is computed when sending, never when drafting.
@Observable
final class Outbox {
    private(set) var pending: [Item] = []
    private(set) var lastSent: ReportCreated?

    nonisolated struct Item: Codable, Identifiable, Sendable {
        var id = UUID()
        var request: CreateReportRequest
        var queuedAt = Date()
    }

    @ObservationIgnored private let api: APIClient
    @ObservationIgnored private let file: URL
    @ObservationIgnored private let monitor = NWPathMonitor()
    @ObservationIgnored private var flushing = false

    init(api: APIClient, file: URL = URL.applicationSupportDirectory.appending(path: "outbox.json")) {
        self.api = api
        self.file = file
        if let data = try? Data(contentsOf: file), let items = try? JSONCoding.decoder().decode([Item].self, from: data) {
            pending = items
        }
    }

    func startMonitoring() {
        monitor.pathUpdateHandler = { @Sendable [weak self] path in
            guard path.status == .satisfied else { return }
            Task { @MainActor in await self?.flush() }
        }
        monitor.start(queue: DispatchQueue(label: "tn.taxistes.outbox"))
    }

    /// Sends now; queues and returns nil when offline. Other errors are thrown to the caller.
    func submit(_ request: CreateReportRequest) async throws -> ReportCreated? {
        do {
            return try await api.createReport(request)
        } catch APIError.offline {
            pending.append(Item(request: request))
            save()
            return nil
        }
    }

    func flush() async {
        guard !flushing, !pending.isEmpty else { return }
        flushing = true
        defer { flushing = false }
        for item in pending {
            do {
                lastSent = try await api.createReport(item.request)
                pending.removeAll { $0.id == item.id }
            } catch APIError.offline {
                break
            } catch let error as APIError where error.status == 429 || (error.status ?? 0) >= 500 {
                break // try again later
            } catch {
                pending.removeAll { $0.id == item.id } // refused for good (e.g. validation): nothing to retry
            }
            save()
        }
        save()
    }

    func discard(_ item: Item) {
        pending.removeAll { $0.id == item.id }
        save()
    }

    private func save() {
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? JSONCoding.encoder().encode(pending).write(to: file, options: .atomic)
    }
}
