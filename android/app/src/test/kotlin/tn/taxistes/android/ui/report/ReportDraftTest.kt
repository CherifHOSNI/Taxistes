package tn.taxistes.android.ui.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import tn.taxistes.android.geo.Area
import tn.taxistes.android.geo.Level
import tn.taxistes.android.net.apiJson
import tn.taxistes.api.models.CreateReportRequest
import tn.taxistes.api.models.LatLon
import tn.taxistes.api.models.ReportLocation
import java.time.LocalDateTime
import java.time.ZoneOffset

class ReportDraftTest {

    private val base = ReportDraft(incidentType = "REFUSED_TO_STOP", occurredAt = LocalDateTime.of(2026, 10, 29, 14, 5))
    private val area = Area("TN-12-51", Level.DELEGATION, "TN-12", "TN-12", null, null, "Ariana Medina", "Ariana Médina",
        "أريانة المدينة", 10.19, 36.86, null, null)

    private fun json(r: CreateReportRequest) = apiJson.encodeToString(CreateReportRequest.serializer(), r)

    @Test
    fun onlyTheTypeAndTimeWhenNothingElseIsFilledIn() {
        val r = base.toRequest(ZoneOffset.ofHours(1))
        assertEquals("REFUSED_TO_STOP", r.incidentType)
        assertEquals("2026-10-29T14:05+01:00", r.occurredAt.toString())
        assertNull(r.location)
        assertNull(r.plate)
        assertNull(r.taxiNumber)
        assertEquals(CreateReportRequest.VehicleKind.TAXI, r.vehicleKind)
        assertEquals(CreateReportRequest.VehicleKind.LOUAGE, base.copy(vehicle = Vehicle.LOUAGE).toRequest().vehicleKind)
    }

    @Test
    fun approximateIsTheDefaultAndIsSnappedOnThePhone() {
        val r = base.copy(lat = 36.80651, lon = 10.18149).toRequest()
        assertEquals(ReportLocation(ReportLocation.Mode.APPROXIMATE, LatLon(36.807, 10.181)), r.location)
    }

    @Test
    fun exactKeepsThePin() {
        val r = base.copy(mode = Mode.EXACT, lat = 36.80651, lon = 10.18149).toRequest()
        assertEquals(LatLon(36.80651, 10.18149), r.location?.point)
    }

    @Test
    fun areaModeSendsTheCodeAndNoCoordinatesEvenIfAPinWasDropped() {
        val r = base.copy(mode = Mode.AREA, area = area, lat = 36.80651, lon = 10.18149).toRequest(ZoneOffset.ofHours(1))
        assertEquals(ReportLocation(ReportLocation.Mode.AREA, areaCode = "TN-12-51"), r.location)
        val body = json(r)
        assertEquals("""{"incidentType":"REFUSED_TO_STOP","occurredAt":"2026-10-29T14:05:00+01:00","location":{"mode":"AREA","areaCode":"TN-12-51"},"vehicleKind":"TAXI"}""", body)
        assertFalse(body, Regex("\"(lat|lon|point)\"|36\\.8|10\\.18").containsMatchIn(body))
    }

    @Test
    fun aPlateIsWrittenLikeTheTunisianPlate() {
        assertEquals("123 تونس 4567", base.copy(plateSeries = " 123", plateNumber = "4567 ").plate)
        assertEquals("", base.plate)
    }
}
