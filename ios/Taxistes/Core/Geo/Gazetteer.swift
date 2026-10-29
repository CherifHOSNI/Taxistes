import Foundation

/// The bundled gazetteer (`GET /areas/bundle`), indexed for on-device lookups so that AREA reports
/// never send coordinates, and for the offline area picker.
nonisolated final class Gazetteer: Sendable {
    nonisolated struct Entry: Sendable, Hashable, Identifiable {
        let code: String
        let level: AreaLevel
        let parent: String?
        let governorate: String?
        let delegation: String?
        let municipality: String?
        let nameEn: String?
        let nameFr: String?
        let nameAr: String?
        let centroid: LatLon?
        let bbox: [Double]?
        let polygons: [[[[Double]]]]?
        /// Square degrees; the server's tie-break for nested polygons.
        let planarArea: Double
        /// Normalised names in all three languages, for search.
        let searchKeys: [String]

        var id: String { code }

        // Codes are unique: don't hash or compare thousands of polygon vertices.
        static func == (a: Entry, b: Entry) -> Bool { a.code == b.code }
        func hash(into hasher: inout Hasher) { hasher.combine(code) }

        func name(_ language: AppLanguage) -> String {
            let preferred: String? = switch language {
            case .en: nameEn
            case .fr: nameFr
            case .ar: nameAr
            }
            return preferred ?? nameFr ?? nameEn ?? nameAr ?? code
        }

        func contains(_ p: LatLon) -> Bool {
            guard let polygons, let bbox, bbox.count == 4,
                  p.lon >= bbox[0], p.lat >= bbox[1], p.lon <= bbox[2], p.lat <= bbox[3] else { return false }
            return GeoMath.multiPolygon(polygons, contains: p)
        }
    }

    /// Where a point falls, as the server's `AreaLocator.locate` would place it.
    nonisolated struct Placement: Sendable, Hashable {
        let area: Entry
        let governorate: Entry?
        let delegation: Entry?
        let municipality: Entry?
    }

    let version: String
    private let entries: [String: Entry]
    private let byLevel: [AreaLevel: [Entry]]
    private let childrenByParent: [String: [Entry]]

    /// Same cap as `AreaLocator.NEIGHBOURHOOD_MAX_METRES`.
    static let neighbourhoodMaxMetres = 1500.0

    init(bundle: AreaBundle) {
        version = bundle.version
        var entries: [String: Entry] = [:]
        for area in bundle.areas where area.level != .sector && area.level != .unknown {
            let names = [area.nameEn, area.nameFr, area.nameAr].compactMap { $0 }
            entries[area.code] = Entry(
                code: area.code, level: area.level, parent: area.parent, governorate: area.governorate,
                delegation: area.delegation, municipality: area.municipality,
                nameEn: area.nameEn, nameFr: area.nameFr, nameAr: area.nameAr,
                centroid: area.centroid.flatMap { $0.count == 2 ? LatLon(lat: $0[1], lon: $0[0]) : nil },
                bbox: area.bbox, polygons: area.polygons,
                planarArea: area.polygons.map(GeoMath.area) ?? 0,
                searchKeys: Set(names.map(Self.searchKey)).sorted())
        }
        self.entries = entries
        byLevel = Dictionary(grouping: entries.values, by: \.level)
        childrenByParent = Dictionary(grouping: entries.values.filter { $0.parent != nil }, by: { $0.parent! })
    }

    convenience init(data: Data) throws {
        self.init(bundle: try JSONCoding.decoder().decode(AreaBundle.self, from: data))
    }

    subscript(code: String?) -> Entry? {
        code.flatMap { entries[$0] }
    }

    var governorates: [Entry] { byLevel[.governorate] ?? [] }

    func children(of code: String) -> [Entry] {
        childrenByParent[code] ?? []
    }

    // MARK: Point lookup

    /// Mirrors `AreaLocator.locate`, as documented on `GET /areas/bundle`.
    func locate(_ p: LatLon) -> Placement? {
        let delegation = containing(.delegation, p)
        let governorate = self[delegation?.governorate]
        let municipality = containing(.municipality, p)
        var neighbourhood = containing(.neighbourhood, p)
        if neighbourhood == nil, let municipality {
            neighbourhood = nearestPointNeighbourhood(in: municipality.code, to: p)
        }
        guard let finest = neighbourhood ?? municipality ?? delegation ?? governorate else { return nil }
        return Placement(area: finest, governorate: governorate, delegation: delegation, municipality: municipality)
    }

    /// The area a reporter picked, with its ancestors (`AreaLocator.of`).
    func placement(of area: Entry) -> Placement {
        Placement(area: area,
                  governorate: area.level == .governorate ? area : self[area.governorate],
                  delegation: area.level == .delegation ? area : self[area.delegation],
                  municipality: area.level == .municipality ? area : self[area.municipality])
    }

    private func containing(_ level: AreaLevel, _ p: LatLon) -> Entry? {
        (byLevel[level] ?? [])
            .filter { $0.contains(p) }
            .min { ($0.planarArea, $0.code) < ($1.planarArea, $1.code) }
    }

    private func nearestPointNeighbourhood(in municipality: String, to p: LatLon) -> Entry? {
        (byLevel[.neighbourhood] ?? [])
            .filter { $0.polygons == nil && $0.municipality == municipality && $0.centroid != nil }
            .map { ($0, GeoMath.distance($0.centroid!, p)) }
            .filter { $0.1 <= Self.neighbourhoodMaxMetres }
            .min { ($0.1, $0.0.code) < ($1.1, $1.0.code) }?.0
    }

    // MARK: Search

    /// Typeahead over the three languages, offline: the search text never leaves the phone.
    /// Names starting with the query come first, then names containing it.
    func search(_ query: String, language: AppLanguage, limit: Int = 30) -> [Entry] {
        let q = Self.searchKey(query)
        guard q.count >= 2 else { return [] }
        let ranked: [(Entry, Int)] = entries.values.compactMap { entry in
            if entry.searchKeys.contains(where: { $0.hasPrefix(q) }) { return (entry, 0) }
            if entry.searchKeys.contains(where: { $0.contains(" " + q) }) { return (entry, 1) }
            if entry.searchKeys.contains(where: { $0.contains(q) }) { return (entry, 2) }
            return nil
        }
        return ranked
            .sorted { ($0.1, $0.0.level.depth, $0.0.name(language)) < ($1.1, $1.0.level.depth, $1.0.name(language)) }
            .prefix(limit).map(\.0)
    }

    /// Lower case, no accents or tashkeel, Arabic letter variants unified (like the server's `taxistes_search_key`).
    static func searchKey(_ text: String) -> String {
        var s = text.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil)
        for (variant, base) in [("أ", "ا"), ("إ", "ا"), ("آ", "ا"), ("ٱ", "ا"), ("ة", "ه"), ("ى", "ي"), ("ـ", "")] {
            s = s.replacingOccurrences(of: variant, with: base)
        }
        s = String(s.unicodeScalars.filter { !(0x064B...0x065F).contains($0.value) && $0.value != 0x0670 })
        let separators = CharacterSet.alphanumerics.inverted
        return s.components(separatedBy: separators).filter { !$0.isEmpty }.joined(separator: " ")
    }
}

nonisolated extension AreaLevel {
    /// Coarsest first, for sorting.
    var depth: Int {
        switch self {
        case .governorate: 0
        case .delegation: 1
        case .municipality: 2
        case .sector: 3
        case .neighbourhood: 4
        case .unknown: 5
        }
    }
}
