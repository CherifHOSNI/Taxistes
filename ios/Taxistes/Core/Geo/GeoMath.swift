import Foundation

/// Geometry shared with the server so a point lands in the same place on both sides.
nonisolated enum GeoMath {
    /// Public grid step, `GeoUtils.COARSE_GRID_DEG` on the server: 0.001° ≈ 111 m × 90 m in Tunisia.
    static let gridStep = 0.001

    /// Same rounding as the server's `Math.round(value / 0.001) / 1000.0` (half up, towards +∞).
    static func snap(_ value: Double) -> Double {
        (value / gridStep + 0.5).rounded(.down) / 1000
    }

    static func snap(_ point: LatLon) -> LatLon {
        LatLon(lat: snap(point.lat), lon: snap(point.lon))
    }

    /// `ST_DistanceSphere`'s sphere radius.
    static let earthRadius = 6_370_986.0

    static func distance(_ a: LatLon, _ b: LatLon) -> Double {
        let φ1 = a.lat * .pi / 180, φ2 = b.lat * .pi / 180
        let dφ = φ2 - φ1, dλ = (b.lon - a.lon) * .pi / 180
        let h = sin(dφ / 2) * sin(dφ / 2) + cos(φ1) * cos(φ2) * sin(dλ / 2) * sin(dλ / 2)
        return 2 * earthRadius * asin(min(1, sqrt(h)))
    }

    /// Even-odd test on one ring of [lon, lat] pairs.
    static func ring(_ ring: [[Double]], contains p: LatLon) -> Bool {
        var inside = false
        var j = ring.count - 1
        for i in 0..<ring.count {
            let xi = ring[i][0], yi = ring[i][1], xj = ring[j][0], yj = ring[j][1]
            if (yi > p.lat) != (yj > p.lat), p.lon < (xj - xi) * (p.lat - yi) / (yj - yi) + xi {
                inside.toggle()
            }
            j = i
        }
        return inside
    }

    /// GeoJSON MultiPolygon: inside one polygon's outer ring and outside its holes.
    static func multiPolygon(_ polygons: [[[[Double]]]], contains p: LatLon) -> Bool {
        polygons.contains { polygon in
            guard let outer = polygon.first, ring(outer, contains: p) else { return false }
            return !polygon.dropFirst().contains { ring($0, contains: p) }
        }
    }

    /// Planar area in square degrees, like `ST_Area` on a 4326 geometry.
    static func area(_ polygons: [[[[Double]]]]) -> Double {
        polygons.reduce(0) { total, polygon in
            guard let outer = polygon.first else { return total }
            return total + abs(shoelace(outer)) - polygon.dropFirst().reduce(0) { $0 + abs(shoelace($1)) }
        }
    }

    private static func shoelace(_ ring: [[Double]]) -> Double {
        guard ring.count > 2 else { return 0 }
        var sum = 0.0
        var j = ring.count - 1
        for i in 0..<ring.count {
            sum += (ring[j][0] + ring[i][0]) * (ring[j][1] - ring[i][1])
            j = i
        }
        return sum / 2
    }
}
