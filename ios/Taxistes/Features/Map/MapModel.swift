import Foundation
import Observation

enum MapPeriod: String, CaseIterable, Hashable {
    case week, month, year, all

    /// `since` rounded to the day (UTC) so requests stay cacheable, like the web.
    func since(now: Date = .now) -> Date? {
        let days: Int? = switch self {
        case .week: 7
        case .month: 30
        case .year: 365
        case .all: nil
        }
        guard let days else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar.startOfDay(for: now.addingTimeInterval(-Double(days) * 86_400))
    }
}

/// Loads what the map shows for the visible box and the current filters.
@Observable
final class MapModel {
    var mode: MapMode = .points { didSet { scheduleReload() } }
    var period: MapPeriod = .month { didSet { scheduleReload() } }
    var types: Set<String> = [] { didSet { scheduleReload() } }

    private(set) var features: [ReportFeatureCollection.Feature] = []
    private(set) var heatmap: Heatmap?
    private(set) var areaStats: AreaStats?
    private(set) var isLoading = false
    private(set) var hasLoaded = false
    private(set) var error: Error?

    /// The server caps point results; at the cap, the user should zoom in.
    static let pointLimit = 500

    @ObservationIgnored private var box: BoundingBox?
    @ObservationIgnored private var zoom = 6.0
    @ObservationIgnored private var reloadTask: Task<Void, Never>?
    @ObservationIgnored private let api: APIClient

    /// The points-of-interest layer (Phase 10), off until asked for; fetched once per language.
    private(set) var showPois = false
    private(set) var pois: [PoiBundle.Poi] = []
    @ObservationIgnored private var poisLanguage: AppLanguage?

    func setPois(_ show: Bool, language: AppLanguage) {
        showPois = show
        guard show, poisLanguage != language else { return }
        poisLanguage = language
        Task {
            do {
                pois = try await api.pois().pois
            } catch {
                poisLanguage = nil
                self.error = error
            }
        }
    }

    init(api: APIClient) {
        self.api = api
        #if DEBUG
        // `-taxistes.debug.mapMode heatmap|zones`, for screenshots (see AppModel.openDebugScreen).
        if let mode = UserDefaults.standard.string(forKey: "taxistes.debug.mapMode").flatMap(MapMode.init(rawValue:)) {
            self.mode = mode
            period = .all
        }
        #endif
    }

    var filter: ReportFilter { ReportFilter(since: period.since(), types: types) }
    var isTruncated: Bool { features.count >= Self.pointLimit }

    func regionChanged(_ box: BoundingBox, zoom: Double) {
        self.box = box
        self.zoom = zoom
        scheduleReload()
    }

    func reload() {
        scheduleReload(delay: .zero)
    }

    /// Debounced so a pan or a series of filter taps sends one request.
    private func scheduleReload(delay: Duration = .milliseconds(350)) {
        reloadTask?.cancel()
        reloadTask = Task {
            try? await Task.sleep(for: delay)
            guard !Task.isCancelled else { return }
            await load()
        }
    }

    private func load() async {
        guard let box else { return }
        isLoading = true
        defer { isLoading = false }
        do {
            switch mode {
            case .points:
                features = try await api.reports(in: box, filter: filter, limit: Self.pointLimit).features
            case .heatmap:
                async let points = api.reports(in: box, filter: filter, limit: Self.pointLimit)
                async let cells = api.heatmap(in: box, zoom: Int(zoom.rounded()), filter: filter)
                (features, heatmap) = try await (points.features, cells)
            case .zones:
                async let points = api.reports(in: box, filter: filter, limit: Self.pointLimit)
                async let stats = api.areaStats(level: zoom < 7.5 ? .governorate : .delegation, in: nil, filter: filter)
                (features, areaStats) = try await (points.features, stats)
            }
            error = nil
            hasLoaded = true
        } catch is CancellationError {
        } catch let error as URLError where error.code == .cancelled {
        } catch {
            self.error = error
        }
    }

    /// Newest first, for the "recent incidents" list.
    var recent: [ReportFeatureCollection.Feature] {
        features.sorted { ($0.properties.occurredAt ?? .distantPast) > ($1.properties.occurredAt ?? .distantPast) }
    }

    func content(reference: ReferenceData, gazetteer: Gazetteer?) -> MapContent {
        var content = MapContent(mode: mode)
        content.showPois = showPois
        content.pois = pois.map { MapContent.PoiPoint(id: $0.id, kind: $0.kind, name: $0.name, coordinate: LatLon(lat: $0.lat, lon: $0.lon)) }
        content.points = features.map { feature in
            MapContent.Point(id: feature.properties.id,
                             coordinate: LatLon(lat: feature.geometry.coordinates[1], lon: feature.geometry.coordinates[0]),
                             severity: reference.type(feature.properties.incidentType)?.severity ?? 3)
        }
        if mode == .heatmap, let heatmap {
            let peak = Double(heatmap.cells.map(\.count).max() ?? 1)
            content.heat = heatmap.cells.map { MapContent.HeatCell(coordinate: LatLon(lat: $0.lat, lon: $0.lon), weight: Double($0.count) / peak) }
        }
        if mode == .zones, let areaStats {
            let peak = Double(areaStats.areas.map(\.count).max() ?? 1)
            content.zones = areaStats.areas.compactMap { stat in
                guard stat.count > 0, let polygons = zonePolygons(stat.code, in: gazetteer) else { return nil }
                return MapContent.Zone(code: stat.code, polygons: polygons, count: stat.count, intensity: Double(stat.count) / peak)
            }
        }
        return content
    }

    /// Governorates carry no polygons in the bundle: draw their délégations instead.
    private func zonePolygons(_ code: String, in gazetteer: Gazetteer?) -> [[[[Double]]]]? {
        guard let gazetteer, let area = gazetteer[code] else { return nil }
        if let polygons = area.polygons { return polygons }
        let parts = gazetteer.children(of: code).filter { $0.level == .delegation }.compactMap(\.polygons).flatMap { $0 }
        return parts.isEmpty ? nil : parts
    }
}

/// `GET /pois`: airports, stations and taxi ranks, named in the app language.
nonisolated struct PoiBundle: Codable, Sendable {
    nonisolated struct Poi: Codable, Sendable, Equatable {
        var id: String
        var kind: String
        var name: String?
        var lat: Double
        var lon: Double
    }

    var version: String
    var attribution: String
    var pois: [Poi]

    /// Kinds of the layer and their dot colour (distinct from the severity scale), as on the web and Android.
    static let kinds: [(kind: String, color: UInt32)] = [
        ("AIRPORT", 0x1B1F2A), ("TRAIN_STATION", 0x0369A1), ("BUS_STATION", 0x7C3AED),
        ("FERRY_TERMINAL", 0x0F766E), ("TAXI_RANK", 0xA16207),
    ]
}

extension APIClient {
    func pois() async throws -> PoiBundle {
        try await send(APIRequest(path: "api/v1/pois"))
    }
}
