package tn.taxistes.android

import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import tn.taxistes.android.data.OutboxWorker
import tn.taxistes.android.ui.report.Mode
import tn.taxistes.android.ui.report.ReportDraft
import tn.taxistes.android.ui.report.toRequest
import java.net.HttpURLConnection
import java.net.URL

/** Reports saved while offline are sent by the worker; ones the server refuses for good are dropped. */
@RunWith(AndroidJUnit4::class)
class OutboxTest {

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TaxistesApp
    private val c get() = app.container

    @Before
    fun backendIsUp() {
        val up = runCatching {
            (URL(c.baseUrl + "actuator/health").openConnection() as HttpURLConnection).run { connectTimeout = 3000; responseCode == 200 }
        }.getOrDefault(false)
        assumeTrue("backend not reachable at ${c.baseUrl}", up)
        runTest { c.outbox.all().forEach { c.outbox.remove(it.id) } }
    }

    @Test
    fun queuedReportsAreSentAndRefusedOnesDropped() = runTest {
        val type = c.incidentTypes.get().first().code!!
        val area = c.gazetteer.load()["TN-12-51"]!!
        c.outbox.add(ReportDraft(incidentType = type, mode = Mode.AREA, area = area).toRequest())
        c.outbox.add(ReportDraft(incidentType = "NOT_A_TYPE").toRequest()) // 400: will never succeed
        assertEquals(2, c.outbox.all().size)

        val result = TestListenableWorkerBuilder<OutboxWorker>(app).build().doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertTrue(c.outbox.all().isEmpty())
    }
}
