import Foundation

// Wire shapes of the Taxistes API v1, mirroring the backend DTOs (`backend/src/main/java/tn/taxistes/**/…Dtos.java`).
// Hand-written like the web client: the exported OpenAPI file still lacks several typed 200 responses (TODO.md).

// MARK: - Shared

nonisolated struct LatLon: Codable, Hashable, Sendable {
    var lat: Double
    var lon: Double
}

nonisolated enum AreaLevel: String, Codable, Sendable, CaseIterable {
    case governorate = "GOVERNORATE"
    case delegation = "DELEGATION"
    case municipality = "MUNICIPALITY"
    case sector = "SECTOR"
    case neighbourhood = "NEIGHBOURHOOD"
    case unknown

    init(from decoder: Decoder) throws {
        self = AreaLevel(rawValue: try decoder.singleValueContainer().decode(String.self)) ?? .unknown
    }
}

/// An administrative area, named in the language of the request.
nonisolated struct Area: Codable, Hashable, Sendable {
    var code: String
    var name: String
    var level: AreaLevel
}

nonisolated enum LocationMode: String, Codable, Sendable, CaseIterable {
    case exact = "EXACT"
    case approximate = "APPROXIMATE"
    case area = "AREA"
}

nonisolated enum ReportStatus: String, Codable, Sendable {
    case pending = "PENDING"
    case published = "PUBLISHED"
    case hidden = "HIDDEN"
    case removed = "REMOVED"
    case withdrawn = "WITHDRAWN"
    case unknown

    init(from decoder: Decoder) throws {
        self = ReportStatus(rawValue: try decoder.singleValueContainer().decode(String.self)) ?? .unknown
    }
}

nonisolated enum ClientPlatform: String, Codable, Sendable {
    case ios = "IOS"
    case android = "ANDROID"
    case web = "WEB"
}

/// RFC 9457 problem details, as returned by every error response.
nonisolated struct Problem: Codable, Sendable {
    var title: String?
    var status: Int?
    var detail: String?
    var code: String?
}

// MARK: - Taxonomy

/// A problem, or praise for a good taxi.
nonisolated enum Polarity: String, Codable, Hashable, Sendable {
    case negative = "NEGATIVE"
    case positive = "POSITIVE"
}

nonisolated struct IncidentType: Codable, Hashable, Sendable, Identifiable {
    var code: String
    var severity: Int
    /// Missing from servers older than the positive reports: a problem then.
    var polarity: Polarity?
    var label: String
    var description: String?
    /// The kinds of vehicle it applies to; missing from servers older than the louages: every kind.
    /// Strings, so a kind added later doesn't break decoding.
    var vehicleKinds: [String]? = nil
    var id: String { code }
    var isPositive: Bool { polarity == .positive }

    func applies(to kind: VehicleKind) -> Bool { vehicleKinds?.contains(kind.rawValue) ?? true }

    static let otherCode = "OTHER"
}

// MARK: - Reports

/// Taxi individuel, taxi collectif or louage (Phase 12); the problems offered depend on it.
nonisolated enum VehicleKind: String, Codable, Hashable, Sendable, CaseIterable {
    case taxi = "TAXI", collective = "COLLECTIVE", louage = "LOUAGE"
}

/// Where it happened. EXACT and APPROXIMATE send `point` only; AREA sends `areaCode` only.
nonisolated struct ReportLocation: Codable, Hashable, Sendable {
    var mode: LocationMode
    var point: LatLon?
    var areaCode: String?
}

nonisolated struct CreateReportRequest: Codable, Hashable, Sendable {
    var taxiNumber: String?
    var plate: String?
    var incidentType: String
    var description: String?
    var occurredAt: Date?
    var location: ReportLocation?
    var vehicleKind: VehicleKind? = nil
}

nonisolated struct ReportCreated: Codable, Sendable {
    var id: UUID
    var status: ReportStatus
    var locationMode: LocationMode?
    var area: Area?
    var governorate: Area?
    var createdAt: Date
    /// Kinds of contact data the server removed from the description (Phase 8); absent from older servers.
    var maskedData: [String]?
    /// Right to attach evidence (Phase 14): attested app reports only, absent otherwise.
    var evidenceUpload: EvidenceUploadGrant?
}

/// Returned with a new report: up to `maxFiles` files with this token, until `expiresAt`.
nonisolated struct EvidenceUploadGrant: Codable, Sendable {
    var token: String
    var expiresAt: Date?
    var maxFiles: Int?
}

/// How much a report can be trusted (server view `report_reliability`). Kept as text so a new level never
/// breaks decoding; `level` maps it.
nonisolated enum Reliability: String, Sendable {
    case low = "LOW", medium = "MEDIUM", high = "HIGH"
}

nonisolated struct ReportCard: Codable, Sendable {
    var id: UUID
    var incidentType: String
    var occurredAt: Date?
    var governorate: Area?
    var area: Area?
    var location: LatLon?
    var locationMode: LocationMode?
    var createdAt: Date?
    var reliability: String?
    /// The author's public pseudonym; nil when sent without an account
    var author: String?
    /// TAXI, COLLECTIVE or LOUAGE; nil from older servers
    var vehicleKind: String? = nil
    /// The taxi, only once its page is public (visibility threshold, plan §9.12)
    var taxi: TaxiRef? = nil
    var reliabilityLevel: Reliability? { reliability.flatMap(Reliability.init(rawValue:)) }
}

/// The taxi a public report is about: enough to recognise it and open its page.
nonisolated struct TaxiRef: Codable, Sendable, Hashable {
    var id: UUID
    var plate: String?
    var taxiNumber: String?
}

nonisolated struct OwnReport: Codable, Sendable, Identifiable {
    var id: UUID
    var incidentType: String
    var status: ReportStatus
    var occurredAt: Date?
    var createdAt: Date?
    var taxiNumber: String?
    var plate: String?
    var description: String?
    var governorate: Area?
    var area: Area?
    var location: LatLon?
    var locationMode: LocationMode?
    /// The author can still take it back: pending or published, and sent less than 30 days ago.
    var withdrawable: Bool?
    var reliability: String?
    /// The author's public pseudonym; nil when sent without an account
    var author: String?
    var reliabilityLevel: Reliability? { reliability.flatMap(Reliability.init(rawValue:)) }
}

nonisolated struct TaxiReportPage: Codable, Sendable {
    var items: [ReportCard]
    var page: Int
    var size: Int
    var totalItems: Int
}

nonisolated struct OwnReportPage: Codable, Sendable {
    var items: [OwnReport]
    var page: Int
    var size: Int
    var totalItems: Int
}

/// The published points of `GET /reports` (a GeoJSON FeatureCollection), reduced to what the map uses.
nonisolated struct ReportFeatureCollection: Codable, Sendable {
    struct Feature: Codable, Sendable {
        struct Geometry: Codable, Sendable { var coordinates: [Double] }
        struct Properties: Codable, Sendable {
            var id: UUID
            var incidentType: String
            var occurredAt: Date?
            var governorate: String?
            var locationMode: LocationMode?
        }
        var geometry: Geometry
        var properties: Properties
    }
    var features: [Feature]
}

nonisolated struct Heatmap: Codable, Sendable {
    struct Cell: Codable, Sendable { var lon: Double; var lat: Double; var count: Int }
    var cellSizeDeg: Double
    var cells: [Cell]
}

nonisolated struct AreaStats: Codable, Sendable {
    struct Stat: Codable, Sendable { var code: String; var name: String; var centroid: LatLon?; var count: Int }
    var level: AreaLevel
    var areas: [Stat]
}

// MARK: - Taxis

nonisolated struct TaxiSummary: Codable, Hashable, Sendable, Identifiable {
    var id: UUID
    var plate: String?
    var taxiNumber: String?
    /// The kind most of its reports give: TAXI, COLLECTIVE or LOUAGE
    var vehicleKind: String? = nil
    var governorate: Area?
    var totalReports: Int
    var positiveReports: Int?
    var negativeReports: Int?
    /// Published reports per reliability level.
    var reliability: ReliabilityCounts?
    /// Share of praise (0…1) where a report weighs 1, 2 or 3 by its reliability.
    var weightedPositiveShare: Double?
    var byIncidentType: [String: Int]
    /// "Liked by passengers": enough praise from several devices over 12 months, and no serious problem.
    var liked: Bool?
    var firstReportedAt: Date?
    var lastReportedAt: Date?
}

nonisolated struct ReliabilityCounts: Codable, Hashable, Sendable {
    var low: Int
    var medium: Int
    var high: Int
}

nonisolated struct TaxiLookup: Codable, Sendable {
    var matches: [TaxiSummary]
}

/// `GET /taxis/ranking`: the best and the worst taxis, never the same taxi in both.
nonisolated struct TaxiRanking: Codable, Sendable {
    var best: [TaxiSummary]
    var worst: [TaxiSummary]
}

// MARK: - Areas

nonisolated struct AreaBundle: Codable, Sendable {
    var version: String
    var areas: [BundleArea]
}

nonisolated struct BundleArea: Codable, Sendable {
    var code: String
    var level: AreaLevel
    var parent: String?
    var governorate: String?
    var delegation: String?
    var municipality: String?
    var nameEn: String?
    var nameFr: String?
    var nameAr: String?
    /// [lon, lat]
    var centroid: [Double]?
    /// [west, south, east, north]
    var bbox: [Double]?
    /// GeoJSON MultiPolygon coordinates, [lon, lat].
    var polygons: [[[[Double]]]]?
}

// MARK: - Identity

nonisolated struct Challenge: Codable, Sendable {
    var challenge: String
    var expiresAt: Date?
}

nonisolated struct KeyProof: Codable, Sendable {
    var publicKeyJwk: String
    var challenge: String
    var signature: String
}

nonisolated struct RegisterRequest: Codable, Sendable {
    var key: KeyProof
    var platform: ClientPlatform
    var locale: String?
}

nonisolated struct LoginRequest: Codable, Sendable {
    var deviceId: UUID
    var challenge: String
    var signature: String
}

nonisolated struct RefreshRequest: Codable, Sendable {
    var refreshToken: String
}

nonisolated struct RecoverRequest: Codable, Sendable {
    var recoveryCode: String?
    var email: String?
    var emailCode: String?
    var key: KeyProof
    var platform: ClientPlatform
}

/// `POST /reports/{id}/flag`: why a published report should be looked at by moderators.
nonisolated struct FlagRequest: Codable, Sendable {
    enum Reason: String, Codable, Sendable, CaseIterable {
        case falseInformation = "FALSE_INFORMATION", personalData = "PERSONAL_DATA", offensive = "OFFENSIVE", spam = "SPAM", other = "OTHER"
    }

    var reason: Reason
    /// Seen by moderators only, at most 500 characters.
    var comment: String?
}

nonisolated struct EmailRequest: Codable, Sendable {
    var email: String
}

nonisolated struct EmailConfirmRequest: Codable, Sendable {
    var email: String
    var code: String
}

nonisolated struct AuthSession: Codable, Sendable {
    var userId: UUID
    var deviceId: UUID
    var pseudonym: String
    var recoveryCode: String?
    var accessToken: String
    var accessTokenExpiresAt: Date
    var refreshToken: String
    var refreshTokenExpiresAt: Date
}

nonisolated struct TokenResponse: Codable, Sendable {
    var accessToken: String
    var accessTokenExpiresAt: Date
    var refreshToken: String
    var refreshTokenExpiresAt: Date
}

nonisolated struct Me: Codable, Sendable {
    struct Recovery: Codable, Sendable {
        var recoveryCode: Bool
        var email: String?
        var emailRecoveryAvailable: Bool
    }
    var id: UUID
    var pseudonym: String
    /// true when the user chose the pseudonym, false when it was generated
    var customPseudonym: Bool?
    var locale: String?
    var createdAt: Date
    var recovery: Recovery
    /// Declared to make my reports more credible; the number itself is never sent back.
    var identityDocument: IdentityDocument?
}

nonisolated struct IdentityDocument: Codable, Sendable {
    /// CIN or STUDENT_CARD
    var type: String
    var declaredAt: Date?
}

nonisolated struct IdentityDocumentRequest: Codable, Sendable {
    var type: String
    var number: String
}

nonisolated struct UpdateMeRequest: Codable, Sendable {
    var locale: String?
    var regeneratePseudonym: Bool?
    /// A pseudonym of my choice; blank goes back to the generated one.
    var pseudonym: String?
}

nonisolated struct Device: Codable, Sendable, Identifiable {
    var id: UUID
    var platform: ClientPlatform?
    var createdAt: Date?
    var lastUsedAt: Date?
    var current: Bool
}

nonisolated struct DeviceList: Codable, Sendable {
    var devices: [Device]
}

nonisolated struct RecoveryCodeResponse: Codable, Sendable {
    var recoveryCode: String
}
