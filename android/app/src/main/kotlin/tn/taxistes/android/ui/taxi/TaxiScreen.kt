package tn.taxistes.android.ui.taxi

import tn.taxistes.android.ui.common.typeColor
import tn.taxistes.android.ui.theme.taxiButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tn.taxistes.android.R
import tn.taxistes.android.data.RecentTaxis
import tn.taxistes.android.geo.Level
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.Dot
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.SectionCard
import tn.taxistes.android.ui.common.container
import tn.taxistes.android.ui.common.formatDate
import tn.taxistes.android.ui.report.PlateInput
import tn.taxistes.android.ui.theme.Tokens
import tn.taxistes.api.infrastructure.Serializer
import tn.taxistes.api.models.IncidentTypeDto
import tn.taxistes.api.models.LookupResponse
import tn.taxistes.api.models.TaxiSummaryDto
import java.text.DateFormat
import java.util.Date
import tn.taxistes.android.ui.common.vehicleLabel

/**
 * Public taxi information, the same for everyone (§9.12). No account involved. [onOpenList] opens the list of a
 * taxi's reports, with the title to show over it; [onReport] opens the report form filled with the taxi, as praise
 * when its flag is true.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaxiScreen(onOpenList: (TaxiSummaryDto, ReportFilter) -> Unit, onReport: (TaxiSummaryDto, Boolean) -> Unit) {
    val c = container()
    val scope = rememberCoroutineScope()
    val lang = AppLanguage.current()
    val index by c.gazetteer.index.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var series by remember { mutableStateOf("") }
    var plateNumber by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var governorate by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<LookupResponse?>(null) }
    var savedAt by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var loading by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf(c.recentTaxis.all()) }
    var types by remember { mutableStateOf<List<IncidentTypeDto>>(emptyList()) }
    LaunchedEffect(lang) { runCatching { c.incidentTypes.get() }.onSuccess { types = it } }
    LaunchedEffect(Unit) { c.gazetteer.load() }

    val governorates = index?.all(Level.GOVERNORATE).orEmpty().sortedBy { it.name(lang) }

    fun search() {
        val plate = if (tab == 0) "$series تونس $plateNumber".trim() else null
        val query = if (tab == 0) "plate:$plate" else "number:$number@${governorate ?: ""}"
        val label = if (tab == 0) plate!! else number + (governorate?.let { g -> " · " + (index?.get(g)?.name(lang) ?: g) } ?: "")
        loading = true
        error = null
        scope.launch {
            try {
                val response = call {
                    if (tab == 0) c.taxisApi.lookup(plate = plate) else c.taxisApi.lookup(number = number, governorate = governorate)
                }
                result = response
                savedAt = null
                c.recentTaxis.remember(RecentTaxis.Entry(query, label, System.currentTimeMillis(),
                    Serializer.kotlinxSerializationJson.encodeToString(LookupResponse.serializer(), response)))
                recent = c.recentTaxis.all()
            } catch (e: Exception) {
                error = e
            } finally {
                loading = false
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.taxi_title), style = MaterialTheme.typography.headlineSmall)
        SecondaryTabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.taxi_by_plate)) })
            Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.taxi_by_number)) })
        }
        if (tab == 0) {
            PlateInput(series, plateNumber, { series = it }, { plateNumber = it })
        } else {
            OutlinedTextField(number, { number = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.taxi_number)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            ExposedDropdownMenuBox(menu, { menu = it }) {
                OutlinedTextField(
                    value = governorate?.let { g -> index?.get(g)?.name(lang) } ?: stringResource(R.string.taxi_any_governorate),
                    onValueChange = {}, readOnly = true, label = { Text(stringResource(R.string.taxi_governorate)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menu) },
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                )
                ExposedDropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.taxi_any_governorate)) }, { governorate = null; menu = false })
                    governorates.forEach { g -> DropdownMenuItem({ Text(g.name(lang)) }, { governorate = g.code; menu = false }) }
                }
            }
        }
        val canSearch = if (tab == 0) series.isNotBlank() || plateNumber.isNotBlank() else number.isNotBlank()
        Button(colors = taxiButton(), onClick = ::search, enabled = canSearch && !loading, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (loading) R.string.common_loading else R.string.taxi_search))
        }
        error?.let { ErrorCard(it, onRetry = ::search) }

        result?.let { r ->
            savedAt?.let { Text(stringResource(R.string.taxi_saved_on, DateFormat.getDateTimeInstance().format(Date(it))),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val shown = r.matches.orEmpty().filter { (it.totalReports ?: 0) > 0 }
            if (shown.isEmpty()) Text(stringResource(R.string.taxi_none))
            shown.forEach { TaxiCard(it, types, lang, onOpenList = { filter -> onOpenList(it, filter) },
                onReport = { positive -> onReport(it, positive) }) }
        }

        if (recent.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.taxi_recent), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { c.recentTaxis.clear(); recent = emptyList() }) { Text(stringResource(R.string.taxi_clear_recent)) }
            }
            recent.forEach { entry ->
                Text(entry.label, Modifier.fillMaxWidth().clickable {
                    result = runCatching { Serializer.kotlinxSerializationJson.decodeFromString(LookupResponse.serializer(), entry.responseJson) }.getOrNull()
                    savedAt = entry.savedAt
                    error = null
                }.padding(vertical = 10.dp))
                HorizontalDivider()
            }
        }
    }
}

/**
 * [onOpenList], when given, makes the problem and praise counts open the matching list of reports; [onReport] adds
 * buttons to praise the taxi or report a problem with it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaxiCard(taxi: TaxiSummaryDto, types: List<IncidentTypeDto>, lang: String, onOpenList: ((ReportFilter) -> Unit)? = null,
             onReport: ((Boolean) -> Unit)? = null) {
    SectionCard {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
            taxi.plate?.let { Text(it, style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterVertically)) }
            taxi.vehicleKind?.value?.takeIf { it != "TAXI" }?.let { AssistChip({}, { Text(stringResource(vehicleLabel(it))) }) }
            taxi.taxiNumber?.let { AssistChip({}, { Text("N° $it") }) }
            taxi.governorate?.name?.let { AssistChip({}, { Text(it) }) }
        }
        if (taxi.liked == true) LikedBadge()
        Text((taxi.totalReports ?: 0).toInt().let { pluralStringResource(R.plurals.taxi_total, it, it) }, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val link = if (onOpenList != null) TextDecoration.Underline else null
            Text(stringResource(R.string.taxi_negative, taxi.negativeReports ?: 0), color = Tokens.Danger, style = MaterialTheme.typography.titleSmall,
                textDecoration = link, modifier = Modifier.clickable(enabled = onOpenList != null) { onOpenList?.invoke(ReportFilter.NEGATIVE) })
            Text(stringResource(R.string.taxi_positive, taxi.positiveReports ?: 0), color = Tokens.Good, style = MaterialTheme.typography.titleSmall,
                textDecoration = link, modifier = Modifier.clickable(enabled = onOpenList != null) { onOpenList?.invoke(ReportFilter.POSITIVE) })
        }
        Text(stringResource(R.string.taxi_reliability, taxi.reliability?.high ?: 0, taxi.reliability?.medium ?: 0, taxi.reliability?.low ?: 0)
                + " · " + stringResource(R.string.taxi_weighted_share, Math.round((taxi.weightedPositiveShare ?: 0.0) * 100).toInt()),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        taxi.byIncidentType.orEmpty().forEach { (code, count) ->
            val type = types.firstOrNull { it.code == code }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Dot(typeColor(type))
                Text(type?.label ?: code, Modifier.weight(1f))
                Text("$count", style = MaterialTheme.typography.titleSmall)
            }
        }
        Text(stringResource(R.string.taxi_first_last, formatDate(taxi.firstReportedAt, lang), formatDate(taxi.lastReportedAt, lang)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        onOpenList?.let { open ->
            OutlinedButton(onClick = { open(ReportFilter.ALL) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.taxi_see_all))
            }
        }
        onReport?.let { report ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { report(true) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.taxi_praise)) }
                OutlinedButton(onClick = { report(false) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.taxi_report)) }
            }
        }
    }
}

/** "Liked by passengers" (Phase 11), with the rule behind it read out by TalkBack. */
@Composable
fun LikedBadge() {
    val hint = stringResource(R.string.taxi_liked_hint)
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Tokens.Good.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) { stateDescription = hint },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Filled.Favorite, contentDescription = null, tint = Tokens.Good, modifier = Modifier.size(16.dp))
        Text(stringResource(R.string.taxi_liked), color = Tokens.Good, style = MaterialTheme.typography.labelLarge)
    }
}

/** What titles the list of a taxi's reports: its plate, number and governorate. */
fun TaxiSummaryDto.title(): String =
    listOfNotNull(plate, taxiNumber?.let { "N° $it" }, governorate?.name).joinToString(" · ")
