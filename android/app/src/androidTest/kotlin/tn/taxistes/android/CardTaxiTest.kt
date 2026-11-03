package tn.taxistes.android

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.card.ReportCardSheet
import tn.taxistes.android.ui.report.ReportDraft
import tn.taxistes.android.ui.report.toRequest
import java.net.HttpURLConnection
import java.net.URL

/** The public card names its taxi and opens its summary (needs a running backend, like [BackendFlowTest]). */
@RunWith(AndroidJUnit4::class)
class CardTaxiTest {

    @get:Rule
    val compose = createComposeRule()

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
    }

    @Test
    fun theCardShowsThePlateAndOpensTheTaxi() {
        val series = (100..999).random().toString()
        val number = (1000..9999).random().toString()
        val id = runBlocking {
            c.session.forget()
            val draft = ReportDraft(plateSeries = series, plateNumber = number, incidentType = "LUGGAGE_REFUSED")
            call { c.reportsApi.create(draft.toRequest()) }.id!!
        }
        // a backend with the launch threshold hides the taxi of a single report
        assumeTrue("taxi below the visibility threshold", runBlocking { call { c.reportsApi.card(id) } }.taxi != null)

        compose.setContent { ReportCardSheet(id, onDismiss = {}) }
        compose.waitUntil(10_000) { compose.onAllNodesWithTagExists("card-plate") }
        compose.onNodeWithText("$series TU $number").assertExists()
        compose.onNodeWithTag("card-open-taxi").performClick()
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithText("${series}TU$number", substring = true).assertExists() }.isSuccess }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagExists(tag: String) =
        runCatching { onNodeWithTag(tag, useUnmergedTree = true).assertExists() }.isSuccess
}
