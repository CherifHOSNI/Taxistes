package tn.taxistes.android.ui.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tn.taxistes.api.models.IncidentTypeDto
import tn.taxistes.api.models.IncidentTypeDto.Polarity
import tn.taxistes.api.models.IncidentTypeDto.VehicleKinds

class ReportUiTest {

    private val types = listOf(
        IncidentTypeDto(code = "REFUSED_TO_STOP", severity = 2, polarity = Polarity.NEGATIVE),
        IncidentTypeDto(code = "ACCIDENT", severity = 5, polarity = Polarity.NEGATIVE),
        IncidentTypeDto(code = "GOOD_DRIVING", severity = 1, polarity = Polarity.POSITIVE),
        IncidentTypeDto(code = "METER_OFF_OVERCHARGE", severity = 3, polarity = Polarity.NEGATIVE, vehicleKinds = listOf(VehicleKinds.TAXI)),
        IncidentTypeDto(code = "OVERLOADED", severity = 3, polarity = Polarity.NEGATIVE,
            vehicleKinds = listOf(VehicleKinds.COLLECTIVE, VehicleKinds.LOUAGE)),
    )

    @Test
    fun eachKindOffersItsOwnTypes() {
        assertEquals(listOf("REFUSED_TO_STOP", "ACCIDENT", "METER_OFF_OVERCHARGE"), ReportUi(types = types).shownTypes.map { it.code })
        assertEquals(listOf("GOOD_DRIVING"), ReportUi(positive = true, types = types).shownTypes.map { it.code })
    }

    @Test
    fun eachVehicleOffersItsOwnProblems() {
        val louage = ReportUi(types = types, draft = ReportDraft(vehicle = Vehicle.LOUAGE))
        assertEquals(listOf("REFUSED_TO_STOP", "ACCIDENT", "OVERLOADED"), louage.shownTypes.map { it.code })
    }

    @Test
    fun praiseNeedsAPlateOrANumber() {
        assertFalse(ReportUi().taxiMissing) // a problem may name no taxi
        assertTrue(ReportUi(positive = true).taxiMissing)
        assertFalse(ReportUi(positive = true, draft = ReportDraft(plateSeries = "123", plateNumber = "4567")).taxiMissing)
        assertFalse(ReportUi(positive = true, draft = ReportDraft(taxiNumber = "42")).taxiMissing)
    }
}
