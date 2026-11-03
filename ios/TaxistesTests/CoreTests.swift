import CryptoKit
import Foundation
import Testing
@testable import Taxistes

struct PlateTests {
    @Test func normalisesLikeTheServer() {
        // Cases from the server's PlateNormalizer.
        #expect(Plate.normalize("123 تونس 4567") == "123TU4567")
        #expect(Plate.normalize("123 tu 4567") == "123TU4567")
        #expect(Plate.normalize("١٢٣ تونس ٤٥٦٧") == "123TU4567")
        #expect(Plate.normalize("۱۲۳ تونس ۴۵۶۷") == "123TU4567")
        #expect(Plate.normalize("12") == nil)
        #expect(Plate.normalizeNumber("0042") == "42")
        #expect(Plate.normalizeNumber("0") == "0")
        #expect(Plate.normalizeNumber("1234567") == nil)
    }

    @Test func composesAndDisplays() {
        #expect(Plate.compose(series: "123", number: "4567") == "123 TU 4567")
        #expect(Plate.compose(series: "١٢٣٤", number: "45678") == "123 TU 4567")
        #expect(Plate.compose(series: "", number: "4567") == nil)
        #expect(Plate.display("123TU4567") == "123 TU 4567")
        #expect(Plate.display("RS1234") == "RS1234")
    }
}

struct DeviceKeyTests {
    @Test func jwkAndSignatureVerifyWithCryptoKit() throws {
        let key = DeviceKey.software(P256.Signing.PrivateKey())
        let jwk = try JSONSerialization.jsonObject(with: Data(key.publicJWK.utf8)) as! [String: String]
        #expect(jwk["kty"] == "EC")
        #expect(jwk["crv"] == "P-256")
        let x = try #require(Base64URL.decode(jwk["x"]!)), y = try #require(Base64URL.decode(jwk["y"]!))
        #expect(x.count == 32 && y.count == 32)
        let publicKey = try P256.Signing.PublicKey(x963Representation: Data([0x04]) + x + y)

        let signature = try key.signChallenge("abc123")
        let raw = try #require(Base64URL.decode(signature))
        #expect(raw.count == 64) // r || s
        #expect(!signature.contains("=") && !signature.contains("+") && !signature.contains("/"))
        let ecdsa = try P256.Signing.ECDSASignature(rawRepresentation: raw)
        #expect(publicKey.isValidSignature(ecdsa, for: Data("taxistes-auth-v1:abc123".utf8)))
        #expect(!publicKey.isValidSignature(ecdsa, for: Data("abc123".utf8)))
    }

    @Test func restoresFromItsDataRepresentation() throws {
        let key = try DeviceKey.generate()
        let restored = try DeviceKey(kind: key.kind, data: key.dataRepresentation)
        #expect(restored.publicJWK == key.publicJWK)
    }
}

struct JSONCodingTests {
    @Test func parsesInstantsWithAnyFraction() throws {
        let base = try #require(JSONCoding.parseInstant("2026-10-29T10:15:30Z"))
        #expect(JSONCoding.parseInstant("2026-10-29T10:15:30.5Z") == base.addingTimeInterval(0.5))
        let nanos = try #require(JSONCoding.parseInstant("2026-10-29T10:15:30.123456789Z"))
        #expect(abs(nanos.timeIntervalSince(base) - 0.123456789) < 1e-6)
        #expect(JSONCoding.parseInstant("2026-10-29T11:15:30+01:00") == base)
        #expect(JSONCoding.parseInstant("yesterday") == nil)
    }

    @Test func requestsOmitAbsentFields() throws {
        let request = CreateReportRequest(incidentType: "REFUSED_TO_STOP",
                                          location: ReportLocation(mode: .area, areaCode: "TN-12-51"))
        let json = String(decoding: try JSONCoding.encoder().encode(request), as: UTF8.self)
        #expect(json == #"{"incidentType":"REFUSED_TO_STOP","location":{"areaCode":"TN-12-51","mode":"AREA"}}"#)
    }

    @Test func readsThePolarityOfReportTypes() throws {
        let json = #"[{"code":"GOOD_DRIVING","severity":1,"polarity":"POSITIVE","label":"Good driving"},"#
            + #"{"code":"SMOKING","severity":1,"label":"Smoking"}]"#
        let types = try JSONCoding.decoder().decode([IncidentType].self, from: Data(json.utf8))
        #expect(types[0].isPositive)
        #expect(!types[1].isPositive) // older servers send no polarity: a problem
    }

    @Test func readsReliabilityAndToleratesNewLevels() throws {
        let known = #"{"id":"6f1c2a1e-0000-4000-8000-000000000001","incidentType":"SMOKING","reliability":"HIGH"}"#
        #expect(try JSONCoding.decoder().decode(ReportCard.self, from: Data(known.utf8)).reliabilityLevel == .high)
        let future = #"{"id":"6f1c2a1e-0000-4000-8000-000000000001","incidentType":"SMOKING","reliability":"CERTIFIED"}"#
        #expect(try JSONCoding.decoder().decode(ReportCard.self, from: Data(future.utf8)).reliabilityLevel == nil)
    }

    @Test func toleratesUnknownEnumValues() throws {
        let json = #"{"code":"TN-1","name":"X","level":"PLANET"}"#
        #expect(try JSONCoding.decoder().decode(Area.self, from: Data(json.utf8)).level == .unknown)
    }
}

struct ReportDraftTests {
    @Test func praiseNeedsATaxiAndForgetsTheProblemType() {
        let draft = ReportDraft()
        draft.incidentType = "SMOKING"
        #expect(!draft.taxiMissing) // a problem may name no taxi
        draft.positive = true
        #expect(draft.incidentType == nil)
        #expect(draft.taxiMissing)
        draft.taxiIdentifier = .number
        draft.taxiNumber = "42"
        #expect(!draft.taxiMissing)
        #expect(ReportDraft(prefill: ReportPrefill(positive: true)).positive)
    }

    @Test func approximateIsSnappedOnTheDevice() throws {
        let draft = ReportDraft()
        draft.incidentType = "SMOKING"
        draft.pin = LatLon(lat: 36.806512, lon: 10.181491)
        let location = try #require(draft.request?.location)
        #expect(location.mode == .approximate)
        #expect(location.point == LatLon(lat: 36.807, lon: 10.181))
        #expect(location.areaCode == nil)
    }

    @Test func exactKeepsThePin() throws {
        let draft = ReportDraft()
        draft.incidentType = "SMOKING"
        draft.location = .exact
        draft.pin = LatLon(lat: 36.806512, lon: 10.181491)
        #expect(draft.request?.location?.point == LatLon(lat: 36.806512, lon: 10.181491))
    }

    @Test func areaSendsNoCoordinates() throws {
        let draft = ReportDraft()
        draft.incidentType = "SMOKING"
        draft.pin = LatLon(lat: 36.8, lon: 10.1) // left over from another mode
        draft.location = .area
        draft.areaCode = "TN-12-51"
        let request = try #require(draft.request)
        #expect(request.location == ReportLocation(mode: .area, areaCode: "TN-12-51"))
        let json = String(decoding: try JSONCoding.encoder().encode(request), as: UTF8.self)
        #expect(!json.contains("lat") && !json.contains("point"))
    }

    @Test func unknownPlaceSendsNoLocation() {
        let draft = ReportDraft()
        draft.incidentType = "SMOKING"
        draft.pin = LatLon(lat: 36.8, lon: 10.1)
        draft.location = .none
        #expect(draft.request?.location == nil)
        #expect(draft.locationIsComplete)
    }

    @Test func validatesStepInputs() {
        let draft = ReportDraft()
        draft.plateSeries = "123"
        #expect(draft.taxiIsIncomplete)
        draft.plateNumber = "4567"
        #expect(!draft.taxiIsIncomplete)
        #expect(draft.plate == "123 TU 4567")
        draft.incidentType = IncidentType.otherCode
        #expect(!draft.detailsAreValid)
        draft.details = "  insultes  "
        #expect(draft.detailsAreValid)
        #expect(draft.request?.description == "insultes")
        draft.occurredAt = Date().addingTimeInterval(3600)
        #expect(!draft.dateIsValid)
    }

    @Test func prefillsFromATaxiPage() {
        let fromPlate = ReportDraft(prefill: ReportPrefill(plate: "123TU4567"))
        #expect(fromPlate.plateSeries == "123" && fromPlate.plateNumber == "4567")
        let fromNumber = ReportDraft(prefill: ReportPrefill(taxiNumber: "42"))
        #expect(fromNumber.taxiIdentifier == .number && fromNumber.number == "42")
    }
}

struct MapPeriodTests {
    @Test func sinceIsRoundedToTheUTCDay() throws {
        let now = try #require(JSONCoding.parseInstant("2026-10-29T15:42:00Z"))
        #expect(MapPeriod.week.since(now: now) == JSONCoding.parseInstant("2026-10-22T00:00:00Z"))
        #expect(MapPeriod.all.since(now: now) == nil)
    }
}

struct LocalizationTests {
    @Test(arguments: AppLanguage.allCases)
    func everyLanguageHasTheStrings(_ language: AppLanguage) {
        let defaults = UserDefaults(suiteName: "taxistes.tests.\(language.rawValue)")!
        defaults.set(language.rawValue, forKey: "taxistes.language")
        let l = Localizer(defaults: defaults)
        for key in ["nav.map", "report.where.hint.area", "taxi.noReports.title", "about.credits.body"] {
            #expect(l.t(key) != key, "\(key) missing in \(language)")
        }
        #expect(l.t("report.step", 2, 4).contains("2"))
    }

    @Test(arguments: AppLanguage.allCases)
    func timesUseThe24HourClockAndWesternDigits(_ language: AppLanguage) throws {
        let date = try #require(Calendar.current.date(from: DateComponents(year: 2026, month: 10, day: 29, hour: 17, minute: 13)))
        let text = date.formatted(Date.FormatStyle(date: .omitted, time: .shortened).locale(language.locale))
        #expect(text.contains("17"), "\(language): \(text)")
    }

    @Test func languagesMapToTheAPI() {
        #expect(AppLanguage.ar.apiCode == "ar-TN")
        #expect(AppLanguage.from(apiCode: "ar-TN") == .ar)
        #expect(AppLanguage.ar.layoutDirection == .rightToLeft)
    }
}

struct MapStyleTests {
    @Test func selfHostedStylesFollowTheLanguage() {
        let config = AppConfig(apiBaseURL: URL(string: "https://api.taxistes.tn")!,
                               mapStyleTemplate: "https://taxistes.tn/tiles/styles/{lang}.json")
        #expect(config.mapStyleURL(for: .ar).absoluteString == "https://taxistes.tn/tiles/styles/ar.json")
        #expect(config.mapStyleURL(for: .fr).absoluteString == "https://taxistes.tn/tiles/styles/fr.json")
        #expect(config.mapStyleURL(for: .en).absoluteString == "https://taxistes.tn/tiles/styles/en.json")
    }

    @Test func aStyleWithoutPlaceholderIsKept() {
        let config = AppConfig(apiBaseURL: URL(string: "http://localhost:8080")!, mapStyleTemplate: AppConfig.fallbackMapStyle)
        #expect(config.mapStyleURL(for: .ar).absoluteString == AppConfig.fallbackMapStyle)
    }
}

struct VehicleKindTests {
    @Test func aDraftSendsItsVehicle() throws {
        let draft = ReportDraft(prefill: ReportPrefill(vehicle: .louage))
        draft.incidentType = "OVERLOADED"
        #expect(try #require(draft.request).vehicleKind == .louage)
        #expect(ReportDraft().vehicle == .taxi)
    }

    @Test func typesApplyToTheirVehiclesOnly() throws {
        let json = #"[{"code":"METER_OFF_OVERCHARGE","severity":3,"label":"Meter","vehicleKinds":["TAXI"]},"#
            + #"{"code":"OVERLOADED","severity":3,"label":"Overloaded","vehicleKinds":["COLLECTIVE","LOUAGE","BUS"]},"#
            + #"{"code":"SMOKING","severity":1,"label":"Smoking"}]"#
        let types = try JSONCoding.decoder().decode([IncidentType].self, from: Data(json.utf8))
        #expect(types.filter { $0.applies(to: .louage) }.map(\.code) == ["OVERLOADED", "SMOKING"])
        #expect(types.filter { $0.applies(to: .taxi) }.map(\.code) == ["METER_OFF_OVERCHARGE", "SMOKING"])
    }
}
