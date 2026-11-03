import MapLibre
import SwiftUI

/// Tap to drop the incident pin. In approximate mode the ~100 m grid cell that will actually be
/// stored is drawn around it, so the reporter sees how much is kept.
struct PinPickerMap: UIViewRepresentable {
    @Environment(Localizer.self) private var l
    @Binding var pin: LatLon?
    var showsCell: Bool

    /// Tunis centre, where most reports are expected.
    static let defaultCenter = CLLocationCoordinate2D(latitude: 36.8065, longitude: 10.1815)

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> MLNMapView {
        let map = MLNMapView(frame: .zero, styleURL: AppConfig.current.mapStyleURL(for: l.language))
        map.delegate = context.coordinator
        map.isRotateEnabled = false
        map.isPitchEnabled = false
        map.compassView.isHidden = true
        let center = pin.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lon) } ?? Self.defaultCenter
        map.setCenter(center, zoomLevel: pin == nil ? 11 : 15, animated: false)
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.handleTap(_:)))
        for recognizer in map.gestureRecognizers ?? [] where recognizer is UITapGestureRecognizer {
            tap.require(toFail: recognizer)
        }
        map.addGestureRecognizer(tap)
        map.accessibilityIdentifier = "report.pinMap"
        context.coordinator.map = map
        return map
    }

    func updateUIView(_ map: MLNMapView, context: Context) {
        let coordinator = context.coordinator
        let moved = coordinator.parent.pin != pin
        coordinator.parent = self
        coordinator.sync(recenter: moved)
    }

    final class Coordinator: NSObject, MLNMapViewDelegate {
        var parent: PinPickerMap
        weak var map: MLNMapView?
        private var shown: (pin: LatLon?, cell: Bool)?

        init(_ parent: PinPickerMap) {
            self.parent = parent
        }

        @objc func handleTap(_ recognizer: UITapGestureRecognizer) {
            guard let map else { return }
            let c = map.convert(recognizer.location(in: map), toCoordinateFrom: map)
            parent.pin = LatLon(lat: c.latitude, lon: c.longitude)
        }

        func sync(recenter: Bool) {
            guard let map, shown?.pin != parent.pin || shown?.cell != parent.showsCell else { return }
            map.removeAnnotations(map.annotations ?? [])
            if let pin = parent.pin {
                let coordinate = CLLocationCoordinate2D(latitude: pin.lat, longitude: pin.lon)
                if parent.showsCell {
                    let center = GeoMath.snap(pin)
                    let h = GeoMath.gridStep / 2
                    var corners = [(center.lat - h, center.lon - h), (center.lat - h, center.lon + h),
                                   (center.lat + h, center.lon + h), (center.lat + h, center.lon - h)]
                        .map { CLLocationCoordinate2D(latitude: $0.0, longitude: $0.1) }
                    map.addAnnotation(MLNPolygon(coordinates: &corners, count: UInt(corners.count)))
                }
                let annotation = MLNPointAnnotation()
                annotation.coordinate = coordinate
                map.addAnnotation(annotation)
                if recenter, !map.visibleCoordinateBounds.contains(coordinate) || map.zoomLevel < 13 {
                    map.setCenter(coordinate, zoomLevel: max(map.zoomLevel, 15), animated: true)
                }
            }
            shown = (parent.pin, parent.showsCell)
        }

        func mapView(_ mapView: MLNMapView, alphaForShapeAnnotation annotation: MLNShape) -> CGFloat { 0.25 }

        func mapView(_ mapView: MLNMapView, fillColorForPolygonAnnotation annotation: MLNPolygon) -> UIColor {
            UIColor(hex: 0xFFC727)
        }

        func mapView(_ mapView: MLNMapView, strokeColorForShapeAnnotation annotation: MLNShape) -> UIColor {
            UIColor(hex: 0x1B1F2A)
        }

        func mapView(_ mapView: MLNMapView, viewFor annotation: MLNAnnotation) -> MLNAnnotationView? {
            guard annotation is MLNPointAnnotation else { return nil }
            let view = mapView.dequeueReusableAnnotationView(withIdentifier: "pin") ?? {
                let view = MLNAnnotationView(reuseIdentifier: "pin")
                view.frame = CGRect(x: 0, y: 0, width: 26, height: 26)
                view.layer.cornerRadius = 13
                view.layer.borderWidth = 3
                view.layer.borderColor = UIColor(hex: 0x1B1F2A).cgColor
                view.backgroundColor = UIColor(hex: 0xFFC727)
                return view
            }()
            return view
        }
    }
}

private extension MLNCoordinateBounds {
    func contains(_ c: CLLocationCoordinate2D) -> Bool {
        c.latitude >= sw.latitude && c.latitude <= ne.latitude && c.longitude >= sw.longitude && c.longitude <= ne.longitude
    }
}
