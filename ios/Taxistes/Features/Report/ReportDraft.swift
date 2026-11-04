import Foundation
import Observation

/// Location choice of step 3. `none` = unknown place, still a valid report.
enum LocationChoice: Hashable {
    case approximate, exact, area, none

    var mode: LocationMode? {
        switch self {
        case .approximate: .approximate
        case .exact: .exact
        case .area: .area
        case .none: nil
        }
    }
}

enum TaxiIdentifier: Hashable {
    case plate, number
}

/// Everything the reporter entered, step by step. Only the incident type is required.
@Observable
final class ReportDraft {
    /// Praise for a good taxi rather than a problem: other types, and the taxi becomes required.
    var positive = false {
        didSet { if positive != oldValue { incidentType = nil } }
    }

    // Step 1: which taxi
    var taxiIdentifier: TaxiIdentifier = .plate
    var plateSeries = ""
    var plateNumber = ""
    var taxiNumber = ""
    /// Taxi, taxi collectif or louage: the types of step 2 depend on it.
    var vehicle: VehicleKind = .taxi

    // Step 2: what happened
    var incidentType: String?

    // Step 3: when, where, details
    var occurredAt = Date()
    /// Default = Approximate (plan §9.5).
    var location: LocationChoice = .approximate
    var pin: LatLon?
    var areaCode: String?
    var details = ""

    // Step 4: evidence (Phase 14), sent after the report
    var attachments: [Attachment] = []

    static let detailsLimit = 1000

    init(prefill: ReportPrefill = ReportPrefill()) {
        positive = prefill.positive
        vehicle = prefill.vehicle ?? .taxi
        if let plate = prefill.plate {
            let display = Plate.display(plate).split(separator: " ")
            if display.count == 3 {
                plateSeries = String(display[0])
                plateNumber = String(display[2])
            }
        } else if let number = prefill.taxiNumber {
            taxiIdentifier = .number
            taxiNumber = number
        }
    }

    var plate: String? {
        taxiIdentifier == .plate ? Plate.compose(series: plateSeries, number: plateNumber) : nil
    }

    var number: String? {
        taxiIdentifier == .number ? Plate.normalizeNumber(taxiNumber) : nil
    }

    /// A half-typed plate (series without number or the reverse) would silently be dropped.
    var taxiIsIncomplete: Bool {
        switch taxiIdentifier {
        case .plate: (plateSeries.isEmpty != plateNumber.isEmpty)
        case .number: !taxiNumber.isEmpty && number == nil
        }
    }

    /// Praise only counts for an identified taxi (the server also wants a place with a number alone).
    var taxiMissing: Bool { positive && plate == nil && number == nil }

    var detailsRequired: Bool { incidentType == IncidentType.otherCode }

    var dateIsValid: Bool { occurredAt <= Date().addingTimeInterval(60) }

    var locationIsComplete: Bool {
        switch location {
        case .approximate, .exact: pin != nil
        case .area: areaCode != nil
        case .none: true
        }
    }

    var detailsAreValid: Bool {
        let text = details.trimmingCharacters(in: .whitespacesAndNewlines)
        return text.count <= Self.detailsLimit && (!detailsRequired || !text.isEmpty)
    }

    /// What is actually sent. APPROXIMATE is snapped here, on the device; AREA sends no coordinates.
    var request: CreateReportRequest? {
        guard let incidentType else { return nil }
        let text = details.trimmingCharacters(in: .whitespacesAndNewlines)
        return CreateReportRequest(
            taxiNumber: number,
            plate: plate,
            incidentType: incidentType,
            description: text.isEmpty ? nil : text,
            occurredAt: occurredAt,
            location: reportLocation,
            vehicleKind: vehicle)
    }

    var reportLocation: ReportLocation? {
        switch location {
        case .approximate: pin.map { ReportLocation(mode: .approximate, point: GeoMath.snap($0)) }
        case .exact: pin.map { ReportLocation(mode: .exact, point: $0) }
        case .area: areaCode.map { ReportLocation(mode: .area, areaCode: $0) }
        case .none: nil
        }
    }
}
