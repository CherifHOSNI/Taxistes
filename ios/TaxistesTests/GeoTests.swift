import Foundation
import Testing
@testable import Taxistes

struct GeoMathTests {
    @Test func snapsLikeTheServer() {
        // Same values as the server's GeoUtils.snap (Math.round(v / 0.001) / 1000.0).
        #expect(GeoMath.snap(36.80651) == 36.807)
        #expect(GeoMath.snap(10.18149) == 10.181)
        #expect(GeoMath.snap(10.1815) == 10.182)
        #expect(GeoMath.snap(-0.0004) == 0)
        #expect(GeoMath.snap(LatLon(lat: 36.80651, lon: 10.18149)) == LatLon(lat: 36.807, lon: 10.181))
    }

    @Test func sphericalDistanceUsesThePostGISRadius() {
        let tunis = LatLon(lat: 36.8065, lon: 10.1815)
        let sfax = LatLon(lat: 34.7406, lon: 10.7603)
        #expect(abs(GeoMath.distance(tunis, sfax) - 235_500) < 2_000)
        #expect(GeoMath.distance(tunis, tunis) == 0)
    }

    @Test func multiPolygonRespectsHoles() {
        let square: [[Double]] = [[0, 0], [10, 0], [10, 10], [0, 10], [0, 0]]
        let hole: [[Double]] = [[4, 4], [6, 4], [6, 6], [4, 6], [4, 4]]
        let polygons = [[square, hole]]
        #expect(GeoMath.multiPolygon(polygons, contains: LatLon(lat: 2, lon: 2)))
        #expect(!GeoMath.multiPolygon(polygons, contains: LatLon(lat: 5, lon: 5)))
        #expect(!GeoMath.multiPolygon(polygons, contains: LatLon(lat: 12, lon: 5)))
        #expect(GeoMath.area(polygons) == 96)
    }
}

/// A small synthetic gazetteer around (36.85, 10.18):
/// governorate G ⊃ délégation D (polygon) ; municipality M (polygon) ⊃ quartier N1 (polygon) ;
/// N2 a point-only quartier of M ; D2 a big délégation overlapping D to test the smallest-wins rule.
enum Fixture {
    static func box(_ w: Double, _ s: Double, _ e: Double, _ n: Double) -> [[[[Double]]]] {
        [[[[w, s], [e, s], [e, n], [w, n], [w, s]]]]
    }

    static func area(_ code: String, _ level: AreaLevel, parent: String?, gov: String? = "TN-12", del: String? = nil,
                     mun: String? = nil, fr: String, ar: String? = nil, centroid: [Double]? = nil,
                     polygons: [[[[Double]]]]? = nil) -> BundleArea {
        let ring = polygons?.first?.first
        let bbox = ring.map { ring in
            [ring.map { $0[0] }.min()!, ring.map { $0[1] }.min()!, ring.map { $0[0] }.max()!, ring.map { $0[1] }.max()!]
        }
        return BundleArea(code: code, level: level, parent: parent, governorate: gov, delegation: del, municipality: mun,
                          nameEn: fr, nameFr: fr, nameAr: ar, centroid: centroid ?? ring.map { [$0[0][0], $0[0][1]] },
                          bbox: bbox, polygons: polygons)
    }

    static let gazetteer = Gazetteer(bundle: AreaBundle(version: "test", areas: [
        area("TN-12", .governorate, parent: nil, gov: nil, fr: "Ariana", ar: "أريانة", centroid: [10.18, 36.86]),
        area("TN-12-51", .delegation, parent: "TN-12", fr: "Ariana Médina", ar: "أريانة المدينة", polygons: box(10.10, 36.80, 10.30, 36.95)),
        area("TN-12-99", .delegation, parent: "TN-12", fr: "Grande délégation", polygons: box(10.00, 36.70, 10.50, 37.10)),
        area("TN-12-M1", .municipality, parent: "TN-12", del: "TN-12-51", fr: "Ariana", ar: "بلدية أريانة", polygons: box(10.15, 36.83, 10.25, 36.90)),
        area("OSM-N1", .neighbourhood, parent: "TN-12-M1", del: "TN-12-51", mun: "TN-12-M1", fr: "El Menzah 6", ar: "المنزه 6",
             polygons: box(10.16, 36.84, 10.18, 36.86)),
        area("OSM-N2", .neighbourhood, parent: "TN-12-M1", del: "TN-12-51", mun: "TN-12-M1", fr: "Ennasr", ar: "النصر",
             centroid: [10.23, 36.88]),
    ]))
}

struct GazetteerTests {
    let g = Fixture.gazetteer

    @Test func pointInAPolygonQuartier() throws {
        let placement = try #require(g.locate(LatLon(lat: 36.85, lon: 10.17)))
        #expect(placement.area.code == "OSM-N1")
        #expect(placement.municipality?.code == "TN-12-M1")
        // Both délégations contain the point: the smallest one wins, like ORDER BY ST_Area.
        #expect(placement.delegation?.code == "TN-12-51")
        #expect(placement.governorate?.code == "TN-12")
    }

    @Test func nearestPointQuartierWithinTheCap() throws {
        // ≈ 900 m from Ennasr's point, inside the municipality, outside El Menzah 6.
        let near = try #require(g.locate(LatLon(lat: 36.88, lon: 10.22)))
        #expect(near.area.code == "OSM-N2")
        // ≈ 4.5 km away: falls back to the municipality.
        let far = try #require(g.locate(LatLon(lat: 36.84, lon: 10.24)))
        #expect(far.area.code == "TN-12-M1")
    }

    @Test func outsideMunicipalitiesFallsBackToTheDelegation() throws {
        let placement = try #require(g.locate(LatLon(lat: 36.81, lon: 10.12)))
        #expect(placement.area.code == "TN-12-51")
        #expect(placement.municipality == nil)
        #expect(g.locate(LatLon(lat: 33.0, lon: 9.0)) == nil)
    }

    @Test func pickedAreaCarriesItsAncestors() throws {
        let placement = g.placement(of: try #require(g["OSM-N2"]))
        #expect(placement.municipality?.code == "TN-12-M1")
        #expect(placement.delegation?.code == "TN-12-51")
        #expect(placement.governorate?.code == "TN-12")
    }

    @Test func searchIgnoresAccentsCaseAndArabicVariants() {
        #expect(g.search("menzah", language: .fr).first?.code == "OSM-N1")
        #expect(g.search("MEDINA", language: .fr).first?.code == "TN-12-51")
        #expect(g.search("اريانة", language: .ar).map(\.code).contains("TN-12"))  // أ typed as ا
        #expect(g.search("المنزّه", language: .ar).first?.code == "OSM-N1")       // with a shadda
        #expect(g.search("a", language: .fr).isEmpty)
    }

    @Test func childrenFollowTheParentLinks() {
        #expect(Set(g.children(of: "TN-12-M1").map(\.code)) == ["OSM-N1", "OSM-N2"])
        #expect(g.governorates.map(\.code) == ["TN-12"])
    }

    @Test func namesFallBackAcrossLanguages() throws {
        let big = try #require(g["TN-12-99"])
        #expect(big.name(.ar) == "Grande délégation")
        #expect(try #require(g["TN-12"]).name(.ar) == "أريانة")
    }
}
