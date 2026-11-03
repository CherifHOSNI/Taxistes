import Foundation

/// `west,south,east,north`, the bounding-box format of the API.
nonisolated struct BoundingBox: Hashable, Sendable {
    var west: Double
    var south: Double
    var east: Double
    var north: Double

    var query: String {
        [west, south, east, north].map { String(format: "%.5f", locale: Locale(identifier: "en_US_POSIX"), $0) }
            .joined(separator: ",")
    }

    static let tunisia = BoundingBox(west: 7.5, south: 30.2, east: 11.6, north: 37.6)
}

/// Filters of the map endpoints.
nonisolated struct ReportFilter: Hashable, Sendable {
    var since: Date?
    var types: Set<String> = []

    var query: [URLQueryItem] {
        var items: [URLQueryItem] = []
        if let since { items.append(URLQueryItem(name: "since", value: JSONCoding.formatInstant(since))) }
        if !types.isEmpty { items.append(URLQueryItem(name: "types", value: types.sorted().joined(separator: ","))) }
        return items
    }
}

extension APIClient {
    // MARK: Public reads

    /// Problems and praise; the server lists problems only unless asked.
    /// In the given language rather than the current one, so a slow answer can't come back in another language.
    func incidentTypes(language: AppLanguage? = nil) async throws -> [IncidentType] {
        try await send(APIRequest(path: "api/v1/incident-types", query: [
            URLQueryItem(name: "polarity", value: "ALL"), URLQueryItem(name: "vehicleKind", value: "ALL"),
        ], headers: language.map { ["Accept-Language": $0.apiCode] } ?? [:]))
    }

    func taxiRanking() async throws -> TaxiRanking {
        try await send(APIRequest(path: "api/v1/taxis/ranking"))
    }

    func reports(in box: BoundingBox, filter: ReportFilter, limit: Int = 500) async throws -> ReportFeatureCollection {
        try await send(APIRequest(path: "api/v1/reports",
            query: [URLQueryItem(name: "bbox", value: box.query), URLQueryItem(name: "limit", value: String(limit))] + filter.query))
    }

    func heatmap(in box: BoundingBox, zoom: Int, filter: ReportFilter) async throws -> Heatmap {
        try await send(APIRequest(path: "api/v1/reports/heatmap",
            query: [URLQueryItem(name: "bbox", value: box.query), URLQueryItem(name: "zoom", value: String(zoom))] + filter.query))
    }

    func areaStats(level: AreaLevel, in box: BoundingBox?, filter: ReportFilter) async throws -> AreaStats {
        var query = [URLQueryItem(name: "level", value: level.rawValue)] + filter.query
        if let box { query.append(URLQueryItem(name: "bbox", value: box.query)) }
        return try await send(APIRequest(path: "api/v1/stats/areas", query: query))
    }

    func report(id: UUID) async throws -> ReportCard {
        try await send(APIRequest(path: "api/v1/reports/\(id.uuidString.lowercased())"))
    }

    /// Public cards of one taxi's reports, latest first; `polarity` is NEGATIVE, POSITIVE or ALL.
    func taxiReports(taxiId: UUID, polarity: String, page: Int, size: Int = 20) async throws -> TaxiReportPage {
        try await send(APIRequest(path: "api/v1/taxis/\(taxiId.uuidString.lowercased())/reports", query: [
            URLQueryItem(name: "polarity", value: polarity), URLQueryItem(name: "page", value: String(page)),
            URLQueryItem(name: "size", value: String(size)),
        ]))
    }

    func lookupTaxi(plate: String? = nil, number: String? = nil, governorate: String? = nil) async throws -> TaxiLookup {
        var query: [URLQueryItem] = []
        if let plate { query.append(URLQueryItem(name: "plate", value: plate)) }
        if let number { query.append(URLQueryItem(name: "number", value: number)) }
        if let governorate { query.append(URLQueryItem(name: "governorate", value: governorate)) }
        return try await send(APIRequest(path: "api/v1/taxis/lookup", query: query))
    }

    /// The gazetteer, or nil when `etag` is still current (HTTP 304).
    func areaBundle(etag: String?) async throws -> (data: Data, etag: String?)? {
        var request = APIRequest(path: "api/v1/areas/bundle")
        if let etag { request.headers["If-None-Match"] = etag }
        let (data, response) = try await data(for: request, acceptStatus: [304])
        if response.statusCode == 304 { return nil }
        return (data, response.value(forHTTPHeaderField: "ETag"))
    }

    // MARK: Reporting

    func createReport(_ report: CreateReportRequest) async throws -> ReportCreated {
        try await send(APIRequest(method: "POST", path: "api/v1/reports", body: json(report), auth: .optional, attested: true))
    }

    /// One evidence file, raw bytes (Phase 14). No account token: the upload token is the only credential.
    func uploadEvidence(reportId: UUID, grant: EvidenceUploadGrant, data: Data, mediaType: String) async throws {
        try await sendWithoutResult(APIRequest(method: "POST", path: "api/v1/reports/\(reportId.uuidString.lowercased())/evidence",
            body: data, auth: .none, headers: ["Content-Type": mediaType, "X-Evidence-Token": grant.token], timeout: 180))
    }

    /// Signed in only, attested like a report; 204 also when this account already flagged it.
    func flagReport(id: UUID, _ body: FlagRequest) async throws {
        try await sendWithoutResult(APIRequest(method: "POST", path: "api/v1/reports/\(id.uuidString.lowercased())/flag",
            body: json(body), auth: .required, attested: true))
    }

    // MARK: Identity

    func challenge() async throws -> Challenge {
        try await send(APIRequest(method: "POST", path: "api/v1/auth/challenge"))
    }

    func register(_ body: RegisterRequest) async throws -> AuthSession {
        try await send(APIRequest(method: "POST", path: "api/v1/auth/device/register", body: json(body), attested: true))
    }

    func login(_ body: LoginRequest) async throws -> TokenResponse {
        try await send(APIRequest(method: "POST", path: "api/v1/auth/device/login", body: json(body)))
    }

    func refresh(_ refreshToken: String) async throws -> TokenResponse {
        try await send(APIRequest(method: "POST", path: "api/v1/auth/refresh", body: json(RefreshRequest(refreshToken: refreshToken))))
    }

    func recover(_ body: RecoverRequest) async throws -> AuthSession {
        try await send(APIRequest(method: "POST", path: "api/v1/auth/recover", body: json(body)))
    }

    func requestRecoveryEmail(_ email: String) async throws {
        try await sendWithoutResult(APIRequest(method: "POST", path: "api/v1/auth/recover/email", body: json(EmailRequest(email: email))))
    }

    // MARK: Account

    func me() async throws -> Me {
        try await send(APIRequest(path: "api/v1/me", auth: .required))
    }

    func updateMe(_ body: UpdateMeRequest) async throws -> Me {
        try await send(APIRequest(method: "PATCH", path: "api/v1/me", body: json(body), auth: .required))
    }

    func eraseAccount(withdrawReports: Bool) async throws {
        try await sendWithoutResult(APIRequest(method: "DELETE", path: "api/v1/me",
            query: [URLQueryItem(name: "withdrawReports", value: String(withdrawReports))], auth: .required))
    }

    func myReports(page: Int, size: Int = 20) async throws -> OwnReportPage {
        try await send(APIRequest(path: "api/v1/me/reports",
            query: [URLQueryItem(name: "page", value: String(page)), URLQueryItem(name: "size", value: String(size))], auth: .required))
    }

    func withdrawReport(id: UUID) async throws {
        try await sendWithoutResult(APIRequest(method: "DELETE", path: "api/v1/me/reports/\(id.uuidString.lowercased())", auth: .required))
    }

    func devices() async throws -> DeviceList {
        try await send(APIRequest(path: "api/v1/me/devices", auth: .required))
    }

    func revokeDevice(id: UUID) async throws {
        try await sendWithoutResult(APIRequest(method: "DELETE", path: "api/v1/me/devices/\(id.uuidString.lowercased())", auth: .required))
    }

    func newRecoveryCode() async throws -> RecoveryCodeResponse {
        try await send(APIRequest(method: "POST", path: "api/v1/me/recovery-code", auth: .required))
    }

    func addRecoveryEmail(_ email: String) async throws {
        try await sendWithoutResult(APIRequest(method: "POST", path: "api/v1/me/recovery/email", body: json(EmailRequest(email: email)), auth: .required))
    }

    func confirmRecoveryEmail(_ email: String, code: String) async throws {
        try await sendWithoutResult(APIRequest(method: "POST", path: "api/v1/me/recovery/email/confirm",
            body: json(EmailConfirmRequest(email: email, code: code)), auth: .required))
    }

    func removeRecoveryEmail() async throws {
        try await sendWithoutResult(APIRequest(method: "DELETE", path: "api/v1/me/recovery/email", auth: .required))
    }

    /// Only a keyed hash of the number is stored by the server; it never comes back.
    func declareIdentityDocument(type: String, number: String) async throws -> Me {
        try await send(APIRequest(method: "POST", path: "api/v1/me/identity-document",
            body: json(IdentityDocumentRequest(type: type, number: number)), auth: .required))
    }

    func removeIdentityDocument() async throws {
        try await sendWithoutResult(APIRequest(method: "DELETE", path: "api/v1/me/identity-document", auth: .required))
    }
}
