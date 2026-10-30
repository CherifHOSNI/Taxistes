package tn.taxistes.android.ui.taxi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tn.taxistes.android.R
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.Dot
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.ReliabilityChip
import tn.taxistes.android.ui.common.container
import tn.taxistes.android.ui.common.formatDateTime
import tn.taxistes.android.ui.common.typeColor
import tn.taxistes.api.models.IncidentTypeDto
import tn.taxistes.api.models.ReportCardDto
import java.util.UUID

/** Which reports of a taxi to list; [api] is the `polarity` query parameter. */
enum class ReportFilter(val api: String, val label: Int) {
    NEGATIVE("NEGATIVE", R.string.taxi_reports_negative),
    POSITIVE("POSITIVE", R.string.taxi_reports_positive),
    ALL("ALL", R.string.taxi_reports_all),
}

private const val PAGE_SIZE = 20

/**
 * The published reports of one taxi, problems or praise, latest first, as public cards (type, date, coarse
 * place, reliability, the author's pseudonym). A tap opens the full card.
 */
@Composable
fun TaxiReportsScreen(taxiId: UUID, title: String, initial: ReportFilter, onBack: () -> Unit, onOpenReport: (UUID) -> Unit) {
    val c = container()
    val lang = AppLanguage.current()
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(initial) }
    var items by remember { mutableStateOf<List<ReportCardDto>>(emptyList()) }
    var total by remember { mutableLongStateOf(0) }
    var page by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var types by remember { mutableStateOf<List<IncidentTypeDto>>(emptyList()) }
    LaunchedEffect(lang) { runCatching { c.incidentTypes.get() }.onSuccess { types = it } }

    suspend fun load(next: Int) {
        loading = true
        error = null
        try {
            val res = call { c.taxisApi.reports(taxiId, filter.api, next, PAGE_SIZE) }
            items = if (next == 0) res.items.orEmpty() else items + res.items.orEmpty()
            total = res.totalItems ?: 0
            page = next
            loaded = true
        } catch (e: Exception) {
            error = e
        } finally {
            loading = false
        }
    }
    LaunchedEffect(taxiId, filter, lang) { load(0) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text("← " + stringResource(R.string.taxi_reports_back))
            }
            Text(stringResource(R.string.taxi_reports_title), style = MaterialTheme.typography.headlineSmall)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        SecondaryTabRow(selectedTabIndex = filter.ordinal) {
            ReportFilter.entries.forEach { f -> Tab(filter == f, { filter = f }, text = { Text(stringResource(f.label)) }) }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            item {
                error?.let { ErrorCard(it, onRetry = { scope.launch { load(0) } }) }
                if (loaded) {
                    Text(
                        if (items.isEmpty()) stringResource(R.string.taxi_reports_empty)
                        else stringResource(R.string.taxi_reports_count, total.toInt()),
                        Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(items, key = { it.id.toString() }) { r ->
                val type = types.firstOrNull { it.code == r.incidentType }
                Column(Modifier.fillMaxWidth().clickable { r.id?.let(onOpenReport) }.padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Dot(typeColor(type))
                        Text(type?.label ?: r.incidentType.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        ReliabilityChip(r.reliability?.value)
                    }
                    Text(
                        listOfNotNull(formatDateTime(r.occurredAt, lang), r.area?.name,
                            stringResource(R.string.card_author) + " " + (r.author ?: stringResource(R.string.card_anonymous)))
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }
            item {
                if (loading) {
                    Text(stringResource(R.string.common_loading), Modifier.padding(vertical = 12.dp))
                } else if (items.size < total) {
                    OutlinedButton(onClick = { scope.launch { load(page + 1) } }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Text(stringResource(R.string.taxi_reports_more))
                    }
                }
                Text(stringResource(R.string.taxi_disclaimer), Modifier.padding(vertical = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
