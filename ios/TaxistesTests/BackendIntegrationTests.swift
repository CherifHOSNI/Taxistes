import Foundation
import Testing
@testable import Taxistes

/// Runs against a real backend when `TAXISTES_IT_BASE_URL` is set, e.g.
/// `TEST_RUNNER_TAXISTES_IT_BASE_URL=http://localhost:8080 xcodebuild test …` (see ios/README.md).
/// Skipped otherwise, so plain `xcodebuild test` stays offline.
nonisolated enum Backend {
    static let baseURL = ProcessInfo.processInfo.environment["TAXISTES_IT_BASE_URL"].flatMap(URL.init(string:))
    static var enabled: Bool { baseURL != nil }

    @MainActor static func client(language: String = "fr") -> APIClient {
        APIClient(baseURL: baseURL!, installId: UUID().uuidString.lowercased()) { language }
    }
}

@Suite(.serialized, .enabled(if: Backend.enabled, "set TAXISTES_IT_BASE_URL to run against a backend"))
struct BackendIntegrationTests {
    /// A throwaway Keychain service per run, so tests never touch the app's own identity.
    private func makeSession(_ api: APIClient) -> Session {
        Session(api: api, store: IdentityStore(keychain: Keychain(service: "tn.taxistes.it.\(UUID().uuidString)")))
    }

    @Test func identityRegisterRefreshLoginAndErase() async throws {
        let api = Backend.client()
        let session = makeSession(api)
        let recoveryCode = try await session.register(locale: "fr")
        #expect(!recoveryCode.isEmpty)
        #expect(session.isSignedIn)

        let me = try #require(try await session.loadMe())
        #expect(!me.pseudonym.isEmpty)
        #expect(me.locale == "fr")

        // Forced renewal exercises refresh-token rotation; the account stays the same.
        _ = try await session.accessToken(force: true)
        #expect(try await api.me().id == me.id)

        // A second phone recovers the account with the code; the first one is signed out.
        let otherApi = Backend.client()
        let other = makeSession(otherApi)
        let newCode = try await other.recover(code: recoveryCode)
        #expect(newCode != nil)
        #expect(try await otherApi.me().id == me.id)
        #expect(try await session.loadMe() == nil)
        #expect(!session.isSignedIn)

        try await other.erase(withdrawReports: true)
        #expect(!other.isSignedIn)
    }

    @Test func signedInReportsCanBeListedAndWithdrawn() async throws {
        let api = Backend.client()
        let session = makeSession(api)
        _ = try await session.register(locale: "fr")
        let draft = ReportDraft()
        draft.incidentType = "REFUSED_TO_STOP"
        draft.plateSeries = "245"
        draft.plateNumber = "1190"
        draft.pin = LatLon(lat: 36.806512, lon: 10.181491)
        let created = try await api.createReport(try #require(draft.request))
        #expect(created.locationMode == .approximate)
        #expect(created.governorate?.code == "TN-11")

        let mine = try await api.myReports(page: 0)
        let own = try #require(mine.items.first { $0.id == created.id })
        #expect(own.location == LatLon(lat: 36.807, lon: 10.181)) // snapped on the device, kept as is
        #expect(own.plate != nil)

        try await api.withdrawReport(id: created.id)
        #expect(try await api.myReports(page: 0).items.first { $0.id == created.id }?.status == .withdrawn)
        try await session.erase(withdrawReports: true)
    }

    @Test func aSignedInUserFlagsAPublishedReportTwice() async throws {
        let api = Backend.client()
        let session = makeSession(api)
        _ = try await session.register(locale: "fr")
        let draft = ReportDraft()
        draft.incidentType = "SMOKING"
        let created = try await api.createReport(try #require(draft.request))
        // bearer token and attestation path: a missing one would answer 401 or 403; a repeat is still 204
        try await api.flagReport(id: created.id, FlagRequest(reason: .spam, comment: nil))
        try await api.flagReport(id: created.id, FlagRequest(reason: .other, comment: "test"))
        try await session.erase(withdrawReports: true)
    }

    @Test func aLouageReportCarriesItsKind() async throws {
        let api = Backend.client()
        let types = try await api.incidentTypes()
        #expect(types.filter { $0.applies(to: .louage) }.map(\.code).contains("OVERLOADED"))
        #expect(types.first { $0.code == "METER_OFF_OVERCHARGE" }?.applies(to: .louage) == false)
        let draft = ReportDraft(prefill: ReportPrefill(vehicle: .louage))
        draft.incidentType = "OVERLOADED"
        let created = try await api.createReport(try #require(draft.request))
        #expect(try await api.report(id: created.id).vehicleKind == "LOUAGE")
    }

    @Test func areaReportsSendOnlyTheCode() async throws {
        let api = Backend.client()
        let bundle = try #require(try await api.areaBundle(etag: nil))
        let gazetteer = try Gazetteer(data: bundle.data)
        let delegation = try #require(gazetteer.search("ariana medina", language: .fr).first { $0.level == .delegation })

        let created = try await api.createReport(CreateReportRequest(incidentType: "SMOKING",
            location: ReportLocation(mode: .area, areaCode: delegation.code)))
        #expect(created.locationMode == .area)
        #expect(created.area?.code == delegation.code)
        #expect(created.governorate?.code == gazetteer.placement(of: delegation).governorate?.code)

        let card = try await api.report(id: created.id)
        #expect(card.location == nil)
    }

    @Test func bundleIsCachedByETag() async throws {
        let api = Backend.client()
        let first = try #require(try await api.areaBundle(etag: nil))
        let etag = try #require(first.etag)
        #expect(try await api.areaBundle(etag: etag) == nil)
        // GazetteerStore revalidates a copy by its data version alone (e.g. the one shipped in the app).
        let version = try Gazetteer(data: first.data).version
        #expect(try await api.areaBundle(etag: "\"\(version)\"") == nil)
    }

    /// The same point must land in the same area on the phone and on the server (plan §9.8).
    @Test(arguments: [
        LatLon(lat: 36.8442, lon: 10.1655),  // El Menzah 6 (Ariana)
        LatLon(lat: 36.8065, lon: 10.1815),  // Tunis centre
        LatLon(lat: 34.7406, lon: 10.7603),  // Sfax
        LatLon(lat: 35.8256, lon: 10.6370),  // Sousse
        LatLon(lat: 33.8869, lon: 9.5375),   // Gabès region
        LatLon(lat: 36.4513, lon: 10.7357),  // Nabeul
    ])
    func onDeviceLookupMatchesTheServer(_ point: LatLon) async throws {
        let api = Backend.client()
        let bundle = try #require(try await api.areaBundle(etag: nil))
        let local = try Gazetteer(data: bundle.data).locate(point)
        let created = try await api.createReport(CreateReportRequest(incidentType: "SMOKING",
            location: ReportLocation(mode: .exact, point: point)))
        #expect(created.area?.code == local?.area.code, "server \(created.area?.code ?? "nil") ≠ device \(local?.area.code ?? "nil")")
        #expect(created.governorate?.code == local?.governorate?.code)
    }

    /// Denser sweep over Greater Tunis, where municipalities and quartiers are smallest and the
    /// tie-break and distance rules actually matter.
    @Test func onDeviceLookupMatchesTheServerAcrossGreaterTunis() async throws {
        let api = Backend.client()
        let gazetteer = try Gazetteer(data: try #require(try await api.areaBundle(etag: nil)).data)
        var mismatches: [String] = []
        var quartiers = 0
        for lat in stride(from: 36.74, through: 36.92, by: 0.03) {
            for lon in stride(from: 10.06, through: 10.30, by: 0.03) {
                let point = LatLon(lat: lat, lon: lon)
                let local = gazetteer.locate(point)
                // A fresh install id per point: the server also caps reports per install and hour.
                let created = try await Backend.client().createReport(CreateReportRequest(incidentType: "SMOKING",
                    location: ReportLocation(mode: .exact, point: point)))
                if local?.area.level == .neighbourhood { quartiers += 1 }
                if created.area?.code != local?.area.code {
                    mismatches.append("\(lat),\(lon): server \(created.area?.code ?? "nil") device \(local?.area.code ?? "nil")")
                }
            }
        }
        #expect(mismatches.isEmpty, "\(mismatches)")
        #expect(quartiers > 0, "the sweep should exercise the quartier rule")
    }

    @Test func errorsAreLocalised() async throws {
        let api = Backend.client(language: "ar-TN")
        do {
            _ = try await api.createReport(CreateReportRequest(incidentType: "NOT_A_TYPE"))
            Issue.record("expected a 400")
        } catch let error as APIError {
            #expect(error.status == 400)
            #expect(error.problem?.detail?.unicodeScalars.contains { (0x0600...0x06FF).contains($0.value) } == true)
        }
    }
}
