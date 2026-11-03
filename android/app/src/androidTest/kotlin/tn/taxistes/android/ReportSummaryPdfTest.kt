package tn.taxistes.android

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.report.ReportDraft
import tn.taxistes.android.ui.report.ReportSummary
import tn.taxistes.android.ui.report.ReportSummaryPdf
import tn.taxistes.api.models.AreaDto
import tn.taxistes.api.models.ReportCreatedResponse
import java.io.File
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.util.UUID

/**
 * The PDF summary opens as a real PDF in French and in Tunisian. A picture of each first page is left in the app's
 * external files (`summary-<lang>.png`) to look at the Arabic layout: `adb pull` it.
 */
@RunWith(AndroidJUnit4::class)
class ReportSummaryPdfTest {

    private val created = ReportCreatedResponse(
        id = UUID.fromString("9fd59e75-8b62-4283-a154-2f9b9b3fc8cd"),
        status = ReportCreatedResponse.Status.PUBLISHED,
        locationMode = ReportCreatedResponse.LocationMode.APPROXIMATE,
        area = AreaDto(code = "TN-11-01", name = "Tunis"),
        governorate = AreaDto(code = "TN-11", name = "Tunis"),
        createdAt = OffsetDateTime.parse("2026-10-31T19:41:46+01:00"),
    )

    private fun render(lang: String, description: String): Int {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync { AppLanguage.set(lang) }
        val context = instrumentation.targetContext.applicationContext
        val draft = ReportDraft(plateSeries = "123", plateNumber = "4567", taxiNumber = "42",
            incidentType = "REFUSED_TO_STOP", occurredAt = LocalDateTime.of(2026, 10, 31, 19, 30), description = description)
        val summary = ReportSummary.of(created, draft, "Refus", lang)
        val file = File(context.cacheDir, "summary-$lang.pdf")
        file.outputStream().use { ReportSummaryPdf.write(context, summary, lang, it) }
        assertEquals("%PDF", file.readBytes().take(4).toByteArray().decodeToString())

        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                pdf.openPage(0).use { page ->
                    val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    File(context.getExternalFilesDir(null), "summary-$lang.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                return pdf.pageCount
            }
        }
    }

    @Test
    fun frenchSummaryIsOnePage() {
        assertEquals(1, render("fr", "Il a refusé de me prendre à la gare.\nDeuxième ligne."))
    }

    @Test
    fun tunisianSummaryIsOnePage() {
        assertEquals(1, render("ar-TN", "رفض يهزّني من المحطة وسبّني."))
    }

    @Test
    fun aLongDescriptionFlowsOntoASecondPage() {
        assertTrue(render("fr", "Une phrase assez longue pour remplir la page. ".repeat(80)) >= 2)
    }
}
