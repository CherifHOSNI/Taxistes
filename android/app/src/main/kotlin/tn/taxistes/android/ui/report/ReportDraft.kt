package tn.taxistes.android.ui.report

import tn.taxistes.android.geo.Area
import tn.taxistes.api.models.CreateReportRequest
import tn.taxistes.api.models.LatLon
import tn.taxistes.api.models.ReportLocation
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToLong

enum class Mode { APPROXIMATE, EXACT, AREA }

/** Taxi individuel, taxi collectif or louage (Phase 12); the problems offered depend on it. */
enum class Vehicle { TAXI, COLLECTIVE, LOUAGE }

/** What the reporter typed, step by step. Nothing leaves the phone until [toRequest] is sent. */
data class ReportDraft(
    val plateSeries: String = "",
    val plateNumber: String = "",
    val taxiNumber: String = "",
    val incidentType: String? = null,
    val vehicle: Vehicle = Vehicle.TAXI,
    val occurredAt: LocalDateTime = LocalDateTime.now().withSecond(0).withNano(0),
    val mode: Mode = Mode.APPROXIMATE, // §9.5: approximate is the default
    val lat: Double? = null,
    val lon: Double? = null,
    val area: Area? = null,
    val description: String = "",
) {
    /** Tunisian plates read `<series> تونس <number>`; the server normalises any script and spacing. */
    val plate: String
        get() = listOf(plateSeries.trim(), plateNumber.trim()).takeIf { it.any(String::isNotEmpty) }
            ?.let { (series, number) -> "$series تونس $number".trim() } ?: ""

    val hasPoint: Boolean get() = lat != null && lon != null
}

/** The fixed public grid (0.001° ≈ 100 m). APPROXIMATE snaps on the phone; the server snaps again. */
fun snap(value: Double): Double = (value * 1000).roundToLong() / 1000.0

/** Maps the draft onto the API request, leaving out everything left blank. */
fun ReportDraft.toRequest(zone: ZoneId = ZoneId.systemDefault()): CreateReportRequest {
    val location = when (mode) {
        // only the code: AREA never sends coordinates, even if a pin was dropped before switching
        Mode.AREA -> area?.let { ReportLocation(ReportLocation.Mode.AREA, areaCode = it.code) }
        Mode.EXACT -> if (hasPoint) ReportLocation(ReportLocation.Mode.EXACT, LatLon(lat!!, lon!!)) else null
        Mode.APPROXIMATE -> if (hasPoint) ReportLocation(ReportLocation.Mode.APPROXIMATE, LatLon(snap(lat!!), snap(lon!!))) else null
    }
    return CreateReportRequest(
        incidentType = incidentType!!,
        taxiNumber = taxiNumber.trim().ifEmpty { null },
        plate = plate.ifEmpty { null },
        description = description.trim().ifEmpty { null },
        occurredAt = occurredAt.atZone(zone).toOffsetDateTime(),
        location = location,
        vehicleKind = CreateReportRequest.VehicleKind.valueOf(vehicle.name),
    )
}
