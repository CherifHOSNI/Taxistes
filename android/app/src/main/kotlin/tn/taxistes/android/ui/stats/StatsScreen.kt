package tn.taxistes.android.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tn.taxistes.android.R
import tn.taxistes.android.geo.Level
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.SectionCard
import tn.taxistes.android.ui.common.container
import tn.taxistes.android.ui.report.AreaPicker
import tn.taxistes.android.ui.theme.Tokens
import tn.taxistes.api.models.TimeStats
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/**
 * When problems happen in a zone (Phase 10): last 12 months, weekday × 3-hour slot, Tunis time. Zones go down to the
 * municipality and never to a taxi; the server withholds counts under 5.
 */
@Composable
fun StatsScreen(initialArea: String?, onBack: () -> Unit) {
    val c = container()
    val lang = AppLanguage.current()
    var areaCode by remember { mutableStateOf(initialArea) }
    var stats by remember { mutableStateOf<TimeStats?>(null) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var picking by remember { mutableStateOf(false) }

    LaunchedEffect(areaCode, lang, attempt) {
        error = null
        stats = null
        runCatching { call { c.reportsApi.timeStats(areaCode) } }.onSuccess { stats = it }.onFailure { error = it }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
        Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.stats_lead), color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionCard {
            Text(stringResource(R.string.stats_zone), style = MaterialTheme.typography.titleMedium)
            if (areaCode != null) {
                Text(stats?.area?.name ?: areaCode.orEmpty(), fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { areaCode = null; picking = false }) { Text(stringResource(R.string.stats_all_tunisia)) }
            } else if (picking) {
                // a quartier is finer than the statistics go: its municipality (or délégation) is used
                AreaPicker(selected = null) { area ->
                    if (area != null) {
                        areaCode = if (area.level == Level.NEIGHBOURHOOD || area.level == Level.SECTOR)
                            area.municipality ?: area.delegation ?: area.governorate else area.code
                        picking = false
                    }
                }
            } else {
                Text(stringResource(R.string.stats_all_tunisia_shown))
                OutlinedButton(onClick = { picking = true }) { Text(stringResource(R.string.stats_pick_zone)) }
            }
        }

        when {
            stats != null -> StatsBody(stats!!, lang)
            error != null -> ErrorCard(error!!, onRetry = { attempt++ })
            else -> Text(stringResource(R.string.common_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatsBody(s: TimeStats, lang: String) {
    val locale = Locale.forLanguageTag(lang)
    val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
    Text(stringResource(R.string.stats_period, s.total ?: 0L, s.from?.format(dates).orEmpty(), s.to?.format(dates).orEmpty()),
        color = MaterialTheme.colorScheme.onSurfaceVariant)

    val starts = s.slotStarts.orEmpty()
    val cells = s.cells.orEmpty().associateBy { it.weekday to it.slot }
    val max = cells.values.maxOfOrNull { it.count ?: 0L } ?: 0L
    val fewer = stringResource(R.string.stats_fewer)
    val dayWidth = 92.dp
    val cellWidth = 56.dp

    Box(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, Tokens.Border)) {
        Column {
            Row(Modifier.background(MaterialTheme.colorScheme.surface)) {
                Box(Modifier.width(dayWidth))
                starts.forEach { start -> HeaderCell("$start–${start + 3}h", cellWidth) }
                HeaderCell(stringResource(R.string.stats_total), cellWidth)
            }
            (1..7).forEach { day ->
                val name = DayOfWeek.of(day).getDisplayName(TextStyle.FULL, locale)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.width(dayWidth).padding(8.dp), fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium)
                    starts.indices.forEach { slot ->
                        val count = cells[day to slot]?.count
                        // the cell reads as "Monday 06–09h: 12" to a screen reader
                        val label = "$name ${starts[slot]}–${starts[slot] + 3}h: ${count ?: fewer}"
                        val shade = if (count == null || max == 0L) 0f else count.toFloat() / max * 0.55f
                        Text(count?.toString() ?: "<${s.minCount ?: 5}",
                            Modifier.width(cellWidth)
                                .background(Tokens.Danger.copy(alpha = shade).compositeOver(MaterialTheme.colorScheme.surface))
                                .padding(vertical = 10.dp)
                                .clearAndSetSemantics { contentDescription = label },
                            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = Color.Black)
                    }
                    SumCell(s.byWeekday?.getOrNull(day - 1)?.count, cellWidth, s.minCount)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.stats_total), Modifier.width(dayWidth).padding(8.dp), fontWeight = FontWeight.SemiBold)
                starts.indices.forEach { slot -> SumCell(s.bySlot?.getOrNull(slot)?.count, cellWidth, s.minCount) }
                SumCell(s.total, cellWidth, s.minCount)
            }
        }
    }
    Text(stringResource(R.string.stats_legend, s.minCount ?: 5), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (!s.topTypes.isNullOrEmpty()) {
        val c = container()
        var labels by remember { mutableStateOf<Map<String?, String?>>(emptyMap()) }
        LaunchedEffect(lang) { runCatching { c.incidentTypes.get() }.onSuccess { list -> labels = list.associate { it.code to it.label } } }
        SectionCard {
            Text(stringResource(R.string.stats_top_types), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            s.topTypes!!.forEachIndexed { i, t -> Text("${i + 1}. ${labels[t.code] ?: t.code} · ${t.count}") }
        }
    }
}

@Composable
private fun HeaderCell(text: String, width: androidx.compose.ui.unit.Dp) {
    Text(text, Modifier.width(width).padding(vertical = 8.dp), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SumCell(count: Long?, width: androidx.compose.ui.unit.Dp, min: Int?) {
    Text(count?.toString() ?: "<${min ?: 5}", Modifier.width(width).background(Tokens.Background).padding(vertical = 10.dp),
        textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
}
