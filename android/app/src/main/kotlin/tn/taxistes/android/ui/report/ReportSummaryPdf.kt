package tn.taxistes.android.ui.report

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import tn.taxistes.android.R
import tn.taxistes.android.ui.common.formatDateTime
import tn.taxistes.api.models.ReportCreatedResponse
import java.io.OutputStream
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * What the reporter sent, kept as typed: the description is their own text, before the server removed contact
 * data from the stored copy. Never the account or pseudonym.
 */
data class ReportSummary(
    val id: String,
    val sentAt: OffsetDateTime?,
    val typeLabel: String,
    val occurredAt: OffsetDateTime,
    val plate: String,
    val taxiNumber: String,
    val place: String?,
    val locationMode: String?,
    val description: String,
) {
    companion object {
        fun of(created: ReportCreatedResponse, draft: ReportDraft, typeLabel: String, language: String): ReportSummary {
            // in Arabic the right-to-left page lays "123 تونس 4567" out as on the plate; elsewhere the Latin form
            val plate = if (language.startsWith("ar")) draft.plate
            else listOf(draft.plateSeries.trim(), "TU", draft.plateNumber.trim()).takeIf { draft.plate.isNotEmpty() }
                ?.filter(String::isNotEmpty)?.joinToString(" ") ?: ""
            return ReportSummary(
                id = created.id?.toString().orEmpty(),
                sentAt = created.createdAt,
                typeLabel = typeLabel,
                occurredAt = draft.occurredAt.atZone(ZoneId.systemDefault()).toOffsetDateTime(),
                plate = plate,
                taxiNumber = draft.taxiNumber.trim(),
                place = listOfNotNull(created.area?.name, created.governorate?.name).distinct().joinToString(", ").ifEmpty { null },
                locationMode = created.locationMode?.value,
                description = draft.description.trim(),
            )
        }
    }
}

/**
 * Draws the summary on A4 pages with the platform's own text layout, which shapes Arabic and lays it out right to
 * left. Made on the phone and written only where the user chooses. No QR code or signature (decision of 2026-10-31).
 */
object ReportSummaryPdf {
    private const val PAGE_WIDTH = 595 // A4 in points
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 50

    fun fileName(summary: ReportSummary) = "taxistes-${summary.id.take(8)}.pdf"

    fun write(context: Context, summary: ReportSummary, language: String, out: OutputStream) {
        val rtl = language.startsWith("ar")
        val writer = PageWriter(rtl)
        // the document's language, whatever context the caller holds (the application's does not follow the in-app choice)
        val localized = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
        )
        fun s(id: Int, vararg args: Any) = localized.getString(id, *args)
        val notGiven = s(R.string.summary_not_given)

        writer.text("Taxistes", 11f, bold = true)
        writer.text(s(R.string.summary_title), 20f, bold = true)
        writer.rule()
        writer.field(s(R.string.summary_reference), summary.id, ltr = true)
        writer.field(s(R.string.summary_sent_at), formatDateTime(summary.sentAt, language))
        writer.field(s(R.string.summary_type), summary.typeLabel)
        writer.field(s(R.string.summary_occurred_at), formatDateTime(summary.occurredAt, language))
        writer.field(s(R.string.summary_plate), summary.plate.ifEmpty { notGiven })
        writer.field(s(R.string.summary_taxi_number), summary.taxiNumber.ifEmpty { notGiven })
        val mode = when (summary.locationMode) {
            "EXACT" -> s(R.string.location_mode_EXACT)
            "APPROXIMATE" -> s(R.string.location_mode_APPROXIMATE)
            "AREA" -> s(R.string.location_mode_AREA)
            else -> null
        }
        writer.field(s(R.string.summary_place), summary.place?.let { if (mode != null) "$it ($mode)" else it } ?: notGiven)
        writer.space(8)
        writer.text(s(R.string.summary_description), 12f, bold = true)
        writer.text(summary.description.ifEmpty { notGiven }, 11f)
        writer.space(16)
        writer.text(s(R.string.summary_not_complaint), 9.5f, gray = true)
        writer.text(s(R.string.summary_generated, formatDateTime(OffsetDateTime.now(), language)), 9.5f, gray = true)
        writer.finish(out)
    }

    /** Lays text out top to bottom, starting a new page when the next block does not fit. */
    private class PageWriter(private val rtl: Boolean) {
        private val document = PdfDocument()
        private var number = 0
        private var page = newPage()
        private var y = MARGIN.toFloat()
        private val width = PAGE_WIDTH - 2 * MARGIN

        private fun newPage(): PdfDocument.Page =
            document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, ++number).create())

        /** [ltr]: a value that reads left to right whatever the page (the reference), kept on the page's start side. */
        fun text(value: String, size: Float, bold: Boolean = false, gray: Boolean = false, ltr: Boolean = false) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                color = if (gray) Color.rgb(0x33, 0x33, 0x33) else Color.BLACK
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, width)
                .setAlignment(if (ltr && rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(if (rtl && !ltr) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                .setLineSpacing(0f, 1.2f)
                .build()
            if (y + layout.height > PAGE_HEIGHT - MARGIN && y > MARGIN) {
                document.finishPage(page)
                page = newPage()
                y = MARGIN.toFloat()
            }
            page.canvas.save()
            page.canvas.translate(MARGIN.toFloat(), y)
            layout.draw(page.canvas)
            page.canvas.restore()
            y += layout.height + 4
        }

        fun field(label: String, value: String, ltr: Boolean = false) {
            text(label, 9.5f, bold = true, gray = true)
            text(value, 11.5f, ltr = ltr)
            space(4)
        }

        fun rule() {
            space(2)
            page.canvas.drawRect(MARGIN.toFloat(), y, (PAGE_WIDTH - MARGIN).toFloat(), y + 1.5f, Paint().apply { color = Color.BLACK })
            space(12)
        }

        fun space(points: Int) {
            y += points
        }

        fun finish(out: OutputStream) {
            document.finishPage(page)
            document.writeTo(out)
            document.close()
        }
    }
}
