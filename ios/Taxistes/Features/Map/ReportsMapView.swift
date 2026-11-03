import MapLibre
import SwiftUI

/// What the map draws. Built by `MapModel`; the view only renders it.
struct MapContent: Equatable {
    struct Point: Equatable {
        let id: UUID
        let coordinate: LatLon
        let severity: Int
    }

    struct HeatCell: Equatable {
        let coordinate: LatLon
        /// 0…1, relative to the busiest cell.
        let weight: Double
    }

    struct Zone: Equatable {
        let code: String
        let polygons: [[[[Double]]]]
        let count: Int
        /// 0…1, relative to the busiest area.
        let intensity: Double
    }

    struct PoiPoint: Equatable {
        let id: String
        let kind: String
        let name: String?
        let coordinate: LatLon
    }
    var mode: MapMode = .points
    var showPois = false
    var pois: [PoiPoint] = []
    var points: [Point] = []
    var heat: [HeatCell] = []
    var zones: [Zone] = []
}

/// Where the map looks: its centre and zoom level.
struct MapCamera: Equatable {
    var center: CLLocationCoordinate2D
    var zoom: Double

    static func == (a: MapCamera, b: MapCamera) -> Bool {
        a.center.latitude == b.center.latitude && a.center.longitude == b.center.longitude && a.zoom == b.zoom
    }
}

enum MapMode: String, CaseIterable, Hashable {
    case points, heatmap, zones
}

/// MapLibre Native map of published reports: clustered points coloured by severity, a heatmap,
/// or délégations shaded by their number of reports (AREA reports included).
struct ReportsMapView: UIViewRepresentable {
    let styleURL: URL
    let content: MapContent
    /// Opens here instead of framing all of Tunisia.
    var initialCamera: MapCamera? = nil
    var onRegionChange: (BoundingBox, Double) -> Void
    var onCameraChange: (MapCamera) -> Void = { _ in }
    var onSelectReport: (UUID) -> Void
    var onSelectZone: (String) -> Void

    /// Tunisia, framed on first display, and a generous pan limit around it.
    static let initialBounds = MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: 30.2, longitude: 7.5),
                                                   ne: CLLocationCoordinate2D(latitude: 37.6, longitude: 11.6))

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> MLNMapView {
        let map = MLNMapView(frame: .zero, styleURL: styleURL)
        map.delegate = context.coordinator
        map.isRotateEnabled = false
        map.isPitchEnabled = false
        map.compassView.isHidden = true
        map.minimumZoomLevel = 5
        map.maximumZoomLevel = 17
        map.logoView.isHidden = false
        if let camera = initialCamera {
            map.setCenter(camera.center, zoomLevel: camera.zoom, animated: false)
        } else {
            map.setVisibleCoordinateBounds(Self.initialBounds, edgePadding: UIEdgeInsets(top: 80, left: 16, bottom: 120, right: 16), animated: false, completionHandler: nil)
        }
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.handleTap(_:)))
        for recognizer in map.gestureRecognizers ?? [] where recognizer is UITapGestureRecognizer {
            tap.require(toFail: recognizer)
        }
        map.addGestureRecognizer(tap)
        map.accessibilityIdentifier = "map.reports"
        context.coordinator.map = map
        return map
    }

    func updateUIView(_ map: MLNMapView, context: Context) {
        context.coordinator.parent = self
        context.coordinator.render(content)
    }

    final class Coordinator: NSObject, MLNMapViewDelegate {
        var parent: ReportsMapView
        weak var map: MLNMapView?
        private var rendered: MapContent?
        private var pointsSource: MLNShapeSource?
        private var heatSource: MLNShapeSource?
        private var zonesSource: MLNShapeSource?
        private var poisSource: MLNShapeSource?
        private static let poiLayers = PoiBundle.kinds.map { "pois-\($0.kind)" } + ["poi-labels"]

        private static let pointLayers = (1...5).map { "points-\($0)" }
        private static let clusterLayer = "clusters"
        private static let zoneLayer = "zones-fill"

        init(_ parent: ReportsMapView) {
            self.parent = parent
        }

        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            let points = MLNShapeSource(identifier: "reports", shape: nil, options: [
                .clustered: true, .clusterRadius: 44, .maximumZoomLevelForClustering: 14,
            ])
            let heat = MLNShapeSource(identifier: "heat", shape: nil, options: nil)
            let zones = MLNShapeSource(identifier: "zones", shape: nil, options: nil)
            [points, heat, zones].forEach(style.addSource)

            let fill = MLNFillStyleLayer(identifier: Self.zoneLayer, source: zones)
            fill.fillColor = NSExpression(forConstantValue: UIColor(hex: 0xF97316))
            fill.fillOpacity = NSExpression(forKeyPath: "opacity")
            fill.fillOutlineColor = NSExpression(forConstantValue: UIColor(hex: 0xC2410C))
            style.addLayer(fill)

            // points of interest under the reports, labelled from street zoom on
            let pois = MLNShapeSource(identifier: "pois", shape: nil, options: nil)
            style.addSource(pois)
            for (kind, color) in PoiBundle.kinds {
                let layer = MLNCircleStyleLayer(identifier: "pois-\(kind)", source: pois)
                layer.predicate = NSPredicate(format: "kind == %@", kind)
                layer.circleColor = NSExpression(forConstantValue: UIColor(hex: color))
                layer.circleRadius = NSExpression(forConstantValue: 5)
                layer.circleStrokeColor = NSExpression(forConstantValue: UIColor.white)
                layer.circleStrokeWidth = NSExpression(forConstantValue: 1.5)
                layer.isVisible = false
                style.addLayer(layer)
            }
            let labels = MLNSymbolStyleLayer(identifier: "poi-labels", source: pois)
            labels.minimumZoomLevel = 12
            labels.text = NSExpression(forKeyPath: "name")
            labels.textFontSize = NSExpression(forConstantValue: 12)
            labels.textFontNames = NSExpression(forConstantValue: ["Noto Sans Regular"])
            labels.textColor = NSExpression(forConstantValue: UIColor(hex: 0x1B1F2A))
            labels.textHaloColor = NSExpression(forConstantValue: UIColor.white)
            labels.textHaloWidth = NSExpression(forConstantValue: 1.5)
            labels.textOffset = NSExpression(forConstantValue: NSValue(cgVector: CGVector(dx: 0, dy: 1.1)))
            labels.textAnchor = NSExpression(forConstantValue: "top")
            labels.textOptional = NSExpression(forConstantValue: true)
            labels.isVisible = false
            style.addLayer(labels)
            poisSource = pois

            let heatmap = MLNHeatmapStyleLayer(identifier: "heatmap", source: heat)
            heatmap.heatmapWeight = NSExpression(forKeyPath: "weight")
            heatmap.heatmapRadius = NSExpression(forConstantValue: 28)
            heatmap.heatmapOpacity = NSExpression(forConstantValue: 0.85)
            style.addLayer(heatmap)

            // One layer per severity keeps the styling free of data-driven colour expressions.
            for level in 1...5 {
                let layer = MLNCircleStyleLayer(identifier: Self.pointLayers[level - 1], source: points)
                layer.predicate = NSPredicate(format: "cluster != YES AND severity == %d", level)
                layer.circleColor = NSExpression(forConstantValue: Theme.severityUIColor(level))
                layer.circleRadius = NSExpression(forConstantValue: 8)
                layer.circleStrokeColor = NSExpression(forConstantValue: UIColor.white)
                layer.circleStrokeWidth = NSExpression(forConstantValue: 2)
                style.addLayer(layer)
            }
            let clusters = MLNCircleStyleLayer(identifier: Self.clusterLayer, source: points)
            clusters.predicate = NSPredicate(format: "cluster == YES")
            clusters.circleColor = NSExpression(forConstantValue: UIColor(hex: 0x1B1F2A))
            clusters.circleRadius = NSExpression(forConstantValue: 18)
            clusters.circleStrokeColor = NSExpression(forConstantValue: UIColor(hex: 0xFFC727))
            clusters.circleStrokeWidth = NSExpression(forConstantValue: 3)
            style.addLayer(clusters)
            let counts = MLNSymbolStyleLayer(identifier: "cluster-count", source: points)
            counts.predicate = NSPredicate(format: "cluster == YES")
            counts.text = NSExpression(format: "CAST(point_count, 'NSString')")
            counts.textColor = NSExpression(forConstantValue: UIColor.white)
            counts.textFontSize = NSExpression(forConstantValue: 13)
            counts.textFontNames = NSExpression(forConstantValue: ["Noto Sans Bold"])
            counts.textAllowsOverlap = NSExpression(forConstantValue: true)
            style.addLayer(counts)

            pointsSource = points
            heatSource = heat
            zonesSource = zones
            rendered = nil
            render(parent.content)
            regionChanged(mapView)
        }

        func mapView(_ mapView: MLNMapView, regionDidChangeAnimated animated: Bool) {
            regionChanged(mapView)
        }

        private func regionChanged(_ mapView: MLNMapView) {
            let b = mapView.visibleCoordinateBounds
            let box = BoundingBox(west: max(b.sw.longitude, -180), south: max(b.sw.latitude, -90),
                                  east: min(b.ne.longitude, 180), north: min(b.ne.latitude, 90))
            parent.onRegionChange(box, mapView.zoomLevel)
            parent.onCameraChange(MapCamera(center: mapView.centerCoordinate, zoom: mapView.zoomLevel))
        }

        func render(_ content: MapContent) {
            guard let style = map?.style, let pointsSource, let heatSource, let zonesSource, content != rendered else { return }
            if content.points != rendered?.points {
                pointsSource.shape = MLNShapeCollectionFeature(shapes: content.points.map { point in
                    let feature = MLNPointFeature()
                    feature.coordinate = CLLocationCoordinate2D(latitude: point.coordinate.lat, longitude: point.coordinate.lon)
                    feature.attributes = ["id": point.id.uuidString, "severity": point.severity]
                    return feature
                })
            }
            if content.heat != rendered?.heat {
                heatSource.shape = MLNShapeCollectionFeature(shapes: content.heat.map { cell in
                    let feature = MLNPointFeature()
                    feature.coordinate = CLLocationCoordinate2D(latitude: cell.coordinate.lat, longitude: cell.coordinate.lon)
                    feature.attributes = ["weight": cell.weight]
                    return feature
                })
            }
            if content.zones != rendered?.zones {
                zonesSource.shape = MLNShapeCollectionFeature(shapes: content.zones.map { zone in
                    let feature = MLNMultiPolygonFeature(polygons: zone.polygons.compactMap(Self.polygon))
                    feature.attributes = ["code": zone.code, "count": zone.count, "opacity": 0.12 + 0.6 * zone.intensity]
                    return feature
                })
            }
            for id in Self.pointLayers + [Self.clusterLayer, "cluster-count"] {
                style.layer(withIdentifier: id)?.isVisible = content.mode == .points
            }
            style.layer(withIdentifier: "heatmap")?.isVisible = content.mode == .heatmap
            style.layer(withIdentifier: Self.zoneLayer)?.isVisible = content.mode == .zones
            if content.pois != rendered?.pois, let poisSource {
                poisSource.shape = MLNShapeCollectionFeature(shapes: content.pois.map { poi in
                    let feature = MLNPointFeature()
                    feature.coordinate = CLLocationCoordinate2D(latitude: poi.coordinate.lat, longitude: poi.coordinate.lon)
                    feature.attributes = ["kind": poi.kind, "name": poi.name ?? ""]
                    return feature
                })
            }
            for id in Self.poiLayers { style.layer(withIdentifier: id)?.isVisible = content.showPois }
            rendered = content
        }

        private static func polygon(_ rings: [[[Double]]]) -> MLNPolygon? {
            guard let outer = rings.first else { return nil }
            func coordinates(_ ring: [[Double]]) -> [CLLocationCoordinate2D] {
                ring.map { CLLocationCoordinate2D(latitude: $0[1], longitude: $0[0]) }
            }
            let outerCoordinates = coordinates(outer)
            let holes = rings.dropFirst().map { ring -> MLNPolygon in
                let c = coordinates(ring)
                return MLNPolygon(coordinates: c, count: UInt(c.count))
            }
            return MLNPolygon(coordinates: outerCoordinates, count: UInt(outerCoordinates.count), interiorPolygons: holes)
        }

        @objc func handleTap(_ recognizer: UITapGestureRecognizer) {
            guard let map = map else { return }
            let point = recognizer.location(in: map)
            let area = CGRect(x: point.x - 16, y: point.y - 16, width: 32, height: 32)
            let features = map.visibleFeatures(in: area, styleLayerIdentifiers: Set(Self.pointLayers + [Self.clusterLayer]))
            if let cluster = features.compactMap({ $0 as? MLNPointFeatureCluster }).first, let source = pointsSource {
                let zoom = source.zoomLevel(forExpanding: cluster)
                map.setCenter(cluster.coordinate, zoomLevel: max(zoom, map.zoomLevel + 1), animated: true)
                return
            }
            if let id = features.lazy.compactMap({ $0.attribute(forKey: "id") as? String }).first.flatMap(UUID.init(uuidString:)) {
                parent.onSelectReport(id)
                return
            }
            if let code = map.visibleFeatures(at: point, styleLayerIdentifiers: [Self.zoneLayer])
                .lazy.compactMap({ $0.attribute(forKey: "code") as? String }).first {
                parent.onSelectZone(code)
            }
        }
    }
}
