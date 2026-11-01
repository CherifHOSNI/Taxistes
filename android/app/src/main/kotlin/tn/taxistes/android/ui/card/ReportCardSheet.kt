package tn.taxistes.android.ui.card

import tn.taxistes.android.ui.common.typeColor
import tn.taxistes.android.ui.common.ReliabilityChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tn.taxistes.android.R
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.Dot
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.LabelValue
import tn.taxistes.android.ui.common.container
import tn.taxistes.android.ui.common.formatDateTime
import tn.taxistes.android.ui.theme.Tokens
import tn.taxistes.api.models.IncidentTypeDto
import tn.taxistes.api.models.ReportCardDto
import java.util.UUID

/** Anonymised public card: type, date, area (never a quartier), precision. Never free text or reporter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportCardSheet(id: UUID, onDismiss: () -> Unit, onStats: (String) -> Unit = {}) {
    val c = container()
    val lang = AppLanguage.current()
    var card by remember { mutableStateOf<ReportCardDto?>(null) }
    var types by remember { mutableStateOf<List<IncidentTypeDto>>(emptyList()) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(id) {
        try {
            types = c.incidentTypes.get()
            card = call { c.reportsApi.card(id) }
        } catch (e: Exception) {
            error = e
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            error?.let { ErrorCard(it) }
            card?.let { r ->
                val type = types.firstOrNull { it.code == r.incidentType }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(typeColor(type), 14)
                    Text(type?.label ?: r.incidentType.orEmpty(), style = MaterialTheme.typography.titleLarge)
                }
                type?.description?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                ReliabilityChip(r.reliability?.value)
                Text(stringResource(R.string.reliability_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                LabelValue(stringResource(R.string.card_when), formatDateTime(r.occurredAt, lang))
                val where = r.area?.name ?: stringResource(R.string.card_unknown_place)
                val gov = r.governorate?.name?.takeIf { r.area?.level?.value != "GOVERNORATE" && it != r.area?.name }
                LabelValue(stringResource(R.string.card_where), if (gov != null) "$where · $gov" else where)
                LabelValue(stringResource(R.string.card_author), r.author ?: stringResource(R.string.card_anonymous))
                LabelValue(stringResource(R.string.card_mode), stringResource(when (r.locationMode?.value) {
                    "EXACT" -> R.string.location_mode_EXACT
                    "APPROXIMATE" -> R.string.location_mode_APPROXIMATE
                    "AREA" -> R.string.location_mode_AREA
                    else -> R.string.location_mode_none
                }))
                Text(stringResource(R.string.card_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // the statistics stop at the municipality: a quartier's card points to its governorate
                val statsArea = if (r.area?.level?.value in setOf("NEIGHBOURHOOD", "SECTOR")) r.governorate else r.area ?: r.governorate
                if (statsArea?.code != null && statsArea.name != null) {
                    TextButton(onClick = { onStats(statsArea.code!!) }) { Text(stringResource(R.string.stats_for_area, statsArea.name!!)) }
                }
            }
            if (card == null && error == null) Text(stringResource(R.string.common_loading))
        }
    }
}
