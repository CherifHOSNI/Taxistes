package tn.taxistes.android.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tn.taxistes.android.R
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.SectionCard
import tn.taxistes.android.ui.common.container
import tn.taxistes.android.ui.taxi.LikedBadge
import tn.taxistes.android.ui.taxi.TaxiCard
import tn.taxistes.android.ui.theme.Tokens
import tn.taxistes.android.ui.theme.taxiButton
import tn.taxistes.api.models.IncidentTypeDto
import tn.taxistes.api.models.Ranking
import tn.taxistes.api.models.TaxiSummaryDto

/** Landing tab: the 3 best and the 3 worst taxis, and the two ways to report. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onReportProblem: () -> Unit, onPraise: () -> Unit, onEmergency: () -> Unit, onRights: () -> Unit, onStats: () -> Unit) {
    val c = container()
    val lang = AppLanguage.current()
    var ranking by remember { mutableStateOf<Ranking?>(null) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var types by remember { mutableStateOf<List<IncidentTypeDto>>(emptyList()) }
    var opened by remember { mutableStateOf<TaxiSummaryDto?>(null) }

    LaunchedEffect(lang, attempt) {
        error = null
        runCatching { call { c.taxisApi.ranking() } }.onSuccess { ranking = it }.onFailure { error = it }
        runCatching { c.incidentTypes.get() }.onSuccess { types = it }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.home_lead), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(colors = taxiButton(), onClick = onReportProblem, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.AddCircle, null)
            Text(stringResource(R.string.home_report_problem), Modifier.padding(start = 8.dp))
        }
        Button(onClick = onPraise, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Tokens.Good, contentColor = Color.White)) {
            Icon(Icons.Default.ThumbUp, null)
            Text(stringResource(R.string.home_praise), Modifier.padding(start = 8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEmergency, border = BorderStroke(1.dp, Tokens.Danger),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Tokens.DangerText)) {
                Icon(Icons.Default.Call, null)
                Text(stringResource(R.string.help_emergency), Modifier.padding(start = 8.dp))
            }
            TextButton(onClick = onRights) { Text(stringResource(R.string.help_rights)) }
        }
        OutlinedButton(onClick = onStats, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Schedule, null)
            Text(stringResource(R.string.stats_link), Modifier.padding(start = 8.dp))
        }

        error?.let { ErrorCard(it, onRetry = { attempt++ }) }
        RankingCard(R.string.home_best_title, R.string.home_best_hint, Tokens.Good, ranking?.best, loading = ranking == null && error == null) { opened = it }
        RankingCard(R.string.home_worst_title, R.string.home_worst_hint, Tokens.Danger, ranking?.worst, loading = ranking == null && error == null) { opened = it }
        Text(stringResource(R.string.home_method), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    opened?.let { taxi ->
        ModalBottomSheet(onDismissRequest = { opened = null }) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) { TaxiCard(taxi, types, lang) }
        }
    }
}

@Composable
private fun RankingCard(title: Int, hint: Int, color: Color, taxis: List<TaxiSummaryDto>?, loading: Boolean, onOpen: (TaxiSummaryDto) -> Unit) {
    val lang = AppLanguage.current()
    SectionCard {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, color = color)
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            loading -> Text(stringResource(R.string.common_loading))
            taxis.isNullOrEmpty() -> Text(stringResource(R.string.home_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> taxis.forEachIndexed { i, taxi ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(taxi) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", color = Tokens.textOn(color), style = MaterialTheme.typography.titleSmall)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(plateOf(taxi, lang), style = MaterialTheme.typography.titleMedium)
                        taxi.governorate?.name?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (taxi.liked == true) LikedBadge()
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        ShareBar(taxi)
                        Text(stringResource(R.string.home_balance, taxi.positiveReports ?: 0, taxi.negativeReports ?: 0),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (i < taxis.lastIndex) HorizontalDivider()
            }
        }
    }
}

/** Share of positive reports: blue on red. */
@Composable
private fun ShareBar(taxi: TaxiSummaryDto) {
    val total = (taxi.totalReports ?: 0).coerceAtLeast(1)
    val share = (taxi.positiveReports ?: 0).toFloat() / total
    Box(Modifier.width(64.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Tokens.Danger.copy(alpha = 0.6f))) {
        Box(Modifier.fillMaxWidth(share).height(6.dp).background(Tokens.Good))
    }
}

/** `123TU4567` → `123 TU 4567` (`123 تونس 4567` in Arabic); a taxi known only by its number shows "N° 42". */
internal fun plateOf(taxi: TaxiSummaryDto, lang: String): String {
    val plate = taxi.plate ?: return "N° ${taxi.taxiNumber.orEmpty()}"
    val match = Regex("^(\\d+)TU(\\d+)$").find(plate) ?: return plate
    return "${match.groupValues[1]} ${if (lang == "ar-TN") "تونس" else "TU"} ${match.groupValues[2]}"
}
