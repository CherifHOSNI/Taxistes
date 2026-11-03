package tn.taxistes.android.ui.card

import tn.taxistes.android.ui.common.typeColor
import tn.taxistes.android.ui.common.ReliabilityChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import tn.taxistes.api.models.FlagRequest
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.testTag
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
import tn.taxistes.android.ui.common.vehicleLabel
import tn.taxistes.android.ui.taxi.TaxiCard
import tn.taxistes.android.ui.home.plateOf
import tn.taxistes.api.models.TaxiRefDto
import tn.taxistes.api.models.TaxiSummaryDto

/** Anonymised public card: type, date, area (never a quartier), precision. Never free text or reporter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportCardSheet(id: UUID, onDismiss: () -> Unit, onStats: (String) -> Unit = {}, onAccount: () -> Unit = {}) {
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
                LabelValue(stringResource(R.string.vehicle_label), stringResource(vehicleLabel(r.vehicleKind?.value)))
                // spaced like on the home ranking ("123 TU 4567", "123 تونس 4567")
                r.taxi?.plate?.let { Box(Modifier.testTag("card-plate")) { LabelValue(stringResource(R.string.taxi_plate), plateOf(TaxiSummaryDto(plate = it), lang)) } }
                r.taxi?.taxiNumber?.let { LabelValue(stringResource(R.string.card_taxi_number), it) }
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
                r.taxi?.let { TaxiSection(it, types, lang) }
                Text(stringResource(R.string.card_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // the statistics stop at the municipality: a quartier's card points to its governorate
                val statsArea = if (r.area?.level?.value in setOf("NEIGHBOURHOOD", "SECTOR")) r.governorate else r.area ?: r.governorate
                if (statsArea?.code != null && statsArea.name != null) {
                    TextButton(onClick = { onStats(statsArea.code!!) }) { Text(stringResource(R.string.stats_for_area, statsArea.name!!)) }
                }
                HorizontalDivider()
                FlagSection(id, signedIn = c.session.signedIn, onAccount = onAccount)
            }
            if (card == null && error == null) Text(stringResource(R.string.common_loading))
        }
    }
}

/** The taxi's public summary, found through the lookup like a search for it, opened under the card. */
@Composable
private fun TaxiSection(ref: TaxiRefDto, types: List<IncidentTypeDto>, lang: String) {
    val c = container()
    val scope = rememberCoroutineScope()
    var taxi by remember { mutableStateOf<TaxiSummaryDto?>(null) }
    var missing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    taxi?.let { TaxiCard(it, types, lang); return }
    if (missing) Text(stringResource(R.string.taxi_ref_missing), color = MaterialTheme.colorScheme.onSurfaceVariant)
    error?.let { ErrorCard(it) }
    OutlinedButton(modifier = Modifier.fillMaxWidth().testTag("card-open-taxi"), onClick = {
        error = null
        scope.launch {
            try {
                val found = call {
                    if (ref.plate != null) c.taxisApi.lookup(plate = ref.plate) else c.taxisApi.lookup(number = ref.taxiNumber)
                }
                taxi = found.matches.orEmpty().firstOrNull { it.id == ref.id }
                missing = taxi == null
            } catch (e: Exception) {
                error = e
            }
        }
    }) { Text(stringResource(R.string.card_open_taxi)) }
}

private val FLAG_REASONS = listOf(
    FlagRequest.Reason.FALSE_INFORMATION to R.string.flag_reason_FALSE_INFORMATION,
    FlagRequest.Reason.PERSONAL_DATA to R.string.flag_reason_PERSONAL_DATA,
    FlagRequest.Reason.OFFENSIVE to R.string.flag_reason_OFFENSIVE,
    FlagRequest.Reason.SPAM to R.string.flag_reason_SPAM,
    FlagRequest.Reason.OTHER to R.string.flag_reason_OTHER,
)

/** Flagging for moderators (§9.12): signed-in accounts only, attested like a report. Always 204 on a repeat. */
@Composable
private fun FlagSection(id: UUID, signedIn: Boolean, onAccount: () -> Unit) {
    val c = container()
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf<FlagRequest.Reason?>(null) }
    var comment by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }

    when {
        done -> Text(stringResource(R.string.flag_done), color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        !signedIn -> Column {
            Text(stringResource(R.string.flag_need_account), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onAccount) { Text(stringResource(R.string.flag_to_account)) }
        }
        !open -> TextButton(onClick = { open = true }, modifier = Modifier.testTag("flag-open")) { Text(stringResource(R.string.flag_open)) }
        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.flag_title), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                FLAG_REASONS.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = reason == value, role = Role.RadioButton,
                            onClick = { reason = value }).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = reason == value, onClick = null)
                        Text(stringResource(label), Modifier.padding(start = 8.dp))
                    }
                }
            }
            OutlinedTextField(comment, { comment = it.take(FLAG_COMMENT_MAX) }, Modifier.fillMaxWidth(), minLines = 2,
                label = { Text(stringResource(R.string.flag_comment) + " (" + stringResource(R.string.common_optional) + ")") })
            Text(stringResource(R.string.flag_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (tried && reason == null) {
                Text(stringResource(R.string.flag_pick_reason), color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            error?.let { ErrorCard(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !sending, modifier = Modifier.testTag("flag-send"), onClick = {
                    tried = true
                    val r = reason ?: return@Button
                    sending = true
                    error = null
                    scope.launch {
                        try {
                            call { c.reportsApi.flag(id, FlagRequest(r, comment.trim().ifEmpty { null })) }
                            done = true
                        } catch (e: Exception) {
                            error = e
                        } finally {
                            sending = false
                        }
                    }
                }) { Text(stringResource(R.string.flag_send)) }
                OutlinedButton(onClick = { open = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    }
}

private const val FLAG_COMMENT_MAX = 500
