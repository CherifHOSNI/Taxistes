package tn.taxistes.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import tn.taxistes.android.geo.Level
import tn.taxistes.android.identity.Session
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.report.Mode
import tn.taxistes.android.ui.report.ReportDraft
import tn.taxistes.android.ui.report.toRequest
import java.net.HttpURLConnection
import java.net.URL

/**
 * Identity flow and an AREA report against a running backend (plan §8). Build with
 * `-Ptaxistes.apiBaseUrl.debug=http://10.0.2.2:<port>/` when the backend is not on 8080; skipped when it
 * cannot be reached.
 */
@RunWith(AndroidJUnit4::class)
class BackendFlowTest {

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TaxistesApp
    private val c get() = app.container

    @Before
    fun backendIsUp() {
        val up = runCatching {
            (URL(c.baseUrl + "actuator/health").openConnection() as HttpURLConnection).run {
                connectTimeout = 3000
                responseCode == 200
            }
        }.getOrDefault(false)
        assumeTrue("backend not reachable at ${c.baseUrl}", up)
        c.session.forget()
    }

    @Test
    fun signUpReportInAnAreaWithdrawAndSignOut() = runTest {
        val code = c.session.register("fr")
        assertTrue(code.isNotBlank())
        assertTrue(c.session.state.value is Session.State.SignedIn)
        assertNotNull(c.session.loadMe()?.pseudonym)

        // AREA, picked from the on-device gazetteer: only the code goes out
        val index = c.gazetteer.load()
        val menzah6 = index["OSM-N1164941677"]!!
        assertEquals(Level.NEIGHBOURHOOD, menzah6.level)
        val types = c.incidentTypes.get()
        val created = call {
            c.reportsApi.create(ReportDraft(incidentType = types.first().code, mode = Mode.AREA, area = menzah6).toRequest())
        }
        assertEquals("AREA", created.locationMode?.value)
        assertEquals("OSM-N1164941677", created.area?.code)
        assertEquals("TN-12", created.governorate?.code)

        val mine = call { c.myReportsApi.myReports(0, 20) }.items.orEmpty()
        val own = mine.first { it.id == created.id }
        assertNull(own.location)
        assertEquals("AREA", own.locationMode?.value)

        call { c.myReportsApi.withdraw(created.id!!) }
        assertEquals("WITHDRAWN", call { c.myReportsApi.myReports(0, 20) }.items!!.first { it.id == created.id }.status?.value)

        // the public card never names the quartier
        c.session.signOut()
        assertFalse(c.session.signedIn)
    }

    @Test
    fun aSignedInUserFlagsAPublishedReportTwiceWithoutError() = runTest {
        c.session.register("fr")
        val created = call { c.reportsApi.create(ReportDraft(incidentType = c.incidentTypes.get().first().code).toRequest()) }
        // the path is attested and carries the bearer token: a missing one would answer 401 or 403
        call { c.reportsApi.flag(created.id!!, tn.taxistes.api.models.FlagRequest(tn.taxistes.api.models.FlagRequest.Reason.SPAM)) }
        call { c.reportsApi.flag(created.id!!, tn.taxistes.api.models.FlagRequest(tn.taxistes.api.models.FlagRequest.Reason.OTHER, "test")) }
        c.session.erase(withdrawReports = true)
    }

    @Test
    fun aLouageReportCarriesItsKindAndOnlyLouageProblems() = runTest {
        val louage = c.incidentTypes.get().filter { t -> t.vehicleKinds.orEmpty().any { it.value == "LOUAGE" } }.map { it.code }
        assertTrue("OVERLOADED" in louage)
        assertFalse("METER_OFF_OVERCHARGE" in louage)
        val created = call {
            c.reportsApi.create(ReportDraft(incidentType = "OVERLOADED", vehicle = tn.taxistes.android.ui.report.Vehicle.LOUAGE).toRequest())
        }
        assertEquals("LOUAGE", call { c.reportsApi.card(created.id!!) }.vehicleKind?.value)
    }

    @Test
    fun anAccountMovesToAFreshKeyWithItsRecoveryCode() = runTest {
        val code = c.session.register("en")
        val pseudonym = c.session.loadMe()?.pseudonym
        c.session.forget() // as if the phone was lost: the key is gone

        c.session.recover(code)
        assertEquals(pseudonym, c.session.loadMe()?.pseudonym)
        c.session.erase(withdrawReports = true)
        assertFalse(c.session.signedIn)
    }

    @Test
    fun theOnDeviceLookupAgreesWithTheServerOnARealReport() = runTest {
        val index = c.gazetteer.load()
        val (lat, lon) = 36.8497 to 10.1631 // a street in El Menzah 6
        val placement = index.locate(lon, lat)
        val created = call {
            c.reportsApi.create(ReportDraft(incidentType = c.incidentTypes.get().first().code, mode = Mode.EXACT, lat = lat, lon = lon).toRequest())
        }
        assertEquals(placement.area?.code, created.area?.code)
        assertEquals(placement.governorate?.code, created.governorate?.code)
    }
}
