package tn.taxistes.android.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import tn.taxistes.api.models.TaxiSummaryDto

class PlateTest {

    @Test
    fun platesAreSpacedInTheScriptOfTheLanguage() {
        val taxi = TaxiSummaryDto(plate = "123TU4567")
        assertEquals("123 TU 4567", plateOf(taxi, "fr"))
        assertEquals("123 تونس 4567", plateOf(taxi, "ar-TN"))
    }

    @Test
    fun aTaxiWithoutPlateShowsItsNumber() {
        assertEquals("N° 42", plateOf(TaxiSummaryDto(taxiNumber = "42"), "fr"))
    }
}
