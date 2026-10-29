import Foundation
import Testing
@testable import Taxistes

/// The phone must place a GPS fix exactly where the server would (plan §9.8): every point of the
/// fixture exported by the backend's `GazetteerExportIT` is resolved again on the same bundle.
/// Same files and cases as Android's `AreaIndexParityTest`.
struct AreaLookupParityTests {
    struct Fixture: Decodable {
        struct Case: Decodable {
            let lon: Double
            let lat: Double
            let area: String?
            let governorate: String?
            let delegation: String?
            let municipality: String?
        }
        let version: String
        let cases: [Case]
    }

    static let resources = Bundle(for: BundleToken.self)
    static let gazetteer = try! Gazetteer(data: Data(contentsOf: resources.url(forResource: "gazetteer-bundle", withExtension: "json")!))
    static let fixture = try! JSONDecoder().decode(Fixture.self,
        from: Data(contentsOf: resources.url(forResource: "area-lookup-fixture", withExtension: "json")!))

    @Test func fixtureMatchesTheBundle() {
        #expect(Self.fixture.version == Self.gazetteer.version)
        #expect(Self.fixture.cases.count > 1000)
    }

    @Test func everyPointResolvesLikeOnTheServer() {
        let mismatches = Self.fixture.cases.compactMap { c -> String? in
            let p = Self.gazetteer.locate(LatLon(lat: c.lat, lon: c.lon))
            let got = [p?.area.code, p?.governorate?.code, p?.delegation?.code, p?.municipality?.code]
            let want = [c.area, c.governorate, c.delegation, c.municipality]
            return got == want ? nil : "(\(c.lon), \(c.lat)): server \(want), phone \(got)"
        }
        #expect(mismatches.isEmpty, "\(mismatches.count)/\(Self.fixture.cases.count) differ:\n\(mismatches.prefix(20).joined(separator: "\n"))")
    }

    @Test func aQuartierPickInheritsItsAncestors() throws {
        let menzah6 = try #require(Self.gazetteer["OSM-N1164941677"])
        let placement = Self.gazetteer.placement(of: menzah6)
        #expect(placement.governorate?.code == "TN-12")
        #expect(placement.delegation?.code == "TN-12-51")
        #expect(placement.municipality?.code == "OSM-R7209680")
    }

    @Test func searchIgnoresAccentsAndArabicVariants() {
        #expect(Self.gazetteer.search("menzah 6", language: .fr).first?.code == "OSM-N1164941677")
        #expect(Self.gazetteer.search("beja", language: .fr).first?.code == "TN-31")
        #expect(Self.gazetteer.search("اريانه", language: .ar).first?.code == "TN-12")
        #expect(Self.gazetteer.search("a", language: .fr).isEmpty)
    }

    @Test func theAppShipsTheSameBundle() throws {
        let shipped = try #require(Bundle.main.url(forResource: "gazetteer-bundle", withExtension: "json"))
        #expect(try Gazetteer(data: Data(contentsOf: shipped)).version == Self.gazetteer.version)
    }
}

private final class BundleToken {}
