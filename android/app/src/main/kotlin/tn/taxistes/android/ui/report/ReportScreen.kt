package tn.taxistes.android.ui.report

import tn.taxistes.android.ui.theme.taxiButton
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.maplibre.android.geometry.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tn.taxistes.android.R
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.Dot
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.LabelValue
import tn.taxistes.android.ui.common.SectionCard
import tn.taxistes.android.ui.common.container
import tn.taxistes.android.ui.common.typeColor
import tn.taxistes.android.ui.theme.Tokens
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import androidx.compose.ui.platform.testTag
import tn.taxistes.android.ui.common.vehicleLabel

@Composable
fun ReportScreen(startPositive: Boolean, onDoneToMap: () -> Unit, onDoneToHome: () -> Unit, onEmergency: () -> Unit, onRights: () -> Unit,
                 plate: String? = null, taxiNumber: String? = null, vehicle: String? = null) {
    val c = container()
    val vm: ReportViewModel = viewModel { ReportViewModel(c, startPositive) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(startPositive) { vm.setPositive(startPositive) }
    // opened from a taxi's page: the taxi is already known
    LaunchedEffect(plate, taxiNumber, vehicle) { vm.prefillTaxi(plate, taxiNumber, vehicle) }
    // praise is not on the incident map: it counts in the taxi's summary and in the ranking
    val leave = if (ui.positive) onDoneToHome else onDoneToMap

    if (ui.queued) {
        Queued(evidenceDropped = ui.attachments.isNotEmpty(), onAnother = vm::reset, onMap = { vm.reset(); leave() })
        return
    }
    ui.created?.let { created ->
        val lang = AppLanguage.current()
        val summary = if (ui.positive) null else remember(created, lang) {
            val label = ui.types.firstOrNull { it.code == ui.draft.incidentType }?.label ?: ui.draft.incidentType.orEmpty()
            ReportSummary.of(created, ui.draft, label, lang)
        }
        Done(ui.positive, created.status?.value == "PUBLISHED", created.area?.name, !created.maskedData.isNullOrEmpty(),
            vm.signedIn, summary, onAnother = vm::reset,
            onLeave = { vm.reset(); leave() }, onEmergency = onEmergency, onRights = onRights,
            evidence = { EvidenceProgress(ui, vm::uploadAttachments) })
        return
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(stringResource(if (ui.positive) R.string.report_title_positive else R.string.report_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { ui.step / ReportUi.STEPS.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.report_step, ui.step, ReportUi.STEPS), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (ui.step) {
                1 -> TaxiStep(ui, vm)
                2 -> TypeStep(ui, vm)
                3 -> WhereStep(ui, vm)
                else -> SendStep(ui, vm)
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ui.step > 1) {
                OutlinedButton(onClick = vm::back, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.common_back)) }
            }
            if (ui.step < ReportUi.STEPS) {
                Button(colors = taxiButton(), onClick = vm::next, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.common_next)) }
            } else {
                Button(colors = taxiButton(), onClick = vm::send, enabled = !ui.sending, modifier = Modifier.weight(1f)) {
                    Text(stringResource(when {
                        ui.sending -> R.string.report_sending
                        ui.positive -> R.string.report_send_positive
                        else -> R.string.report_send
                    }))
                }
            }
        }
    }
}

@Composable
private fun TaxiStep(ui: ReportUi, vm: ReportViewModel) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(selected = !ui.positive, onClick = { vm.setPositive(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
            Text(stringResource(R.string.report_kind_negative), maxLines = 1)
        }
        SegmentedButton(selected = ui.positive, onClick = { vm.setPositive(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2),
            colors = SegmentedButtonDefaults.colors(activeContainerColor = Tokens.Good, activeContentColor = Color.White)) {
            Text(stringResource(R.string.report_kind_positive), maxLines = 1)
        }
    }
    Text(stringResource(R.string.report_taxi_title), style = MaterialTheme.typography.headlineSmall)
    VehicleChooser(ui.draft.vehicle, vm::setVehicle)
    Text(stringResource(if (ui.positive) R.string.report_taxi_hint_positive else R.string.report_taxi_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    PlateInput(ui.draft.plateSeries, ui.draft.plateNumber,
        onSeries = { v -> vm.edit { it.copy(plateSeries = v) } }, onNumber = { v -> vm.edit { it.copy(plateNumber = v) } })
    OutlinedTextField(
        value = ui.draft.taxiNumber, onValueChange = { v -> vm.edit { it.copy(taxiNumber = v.take(32)) } },
        label = { Text(stringResource(R.string.taxi_number)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
    )
    if (ui.showErrors && ui.taxiMissing) Text(stringResource(R.string.report_taxi_required), color = MaterialTheme.colorScheme.error)
}

/** Taxi, taxi collectif or louage; the problems of the next step depend on it. */
@Composable
private fun VehicleChooser(selected: Vehicle, onSelect: (Vehicle) -> Unit) {
    Text(stringResource(R.string.vehicle_label), style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Vehicle.entries.forEachIndexed { i, v ->
            SegmentedButton(selected = selected == v, onClick = { onSelect(v) },
                shape = SegmentedButtonDefaults.itemShape(i, Vehicle.entries.size),
                modifier = Modifier.testTag("vehicle-${v.name}")) {
                Text(stringResource(vehicleLabel(v.name)), maxLines = 1)
            }
        }
    }
}

/**
 * `<series> تونس <number>`, always laid out left to right like the physical plate, also in Arabic.
 */
@Composable
fun PlateInput(series: String, number: String, onSeries: (String) -> Unit, onNumber: (String) -> Unit) {
    Text(stringResource(R.string.taxi_plate), style = MaterialTheme.typography.labelLarge)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(series, { onSeries(it.filter(Char::isDigit).take(3)) }, Modifier.weight(1f),
                label = { Text(stringResource(R.string.taxi_plate_series)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Text(stringResource(R.string.taxi_plate_middle), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            OutlinedTextField(number, { onNumber(it.filter(Char::isDigit).take(4)) }, Modifier.weight(1.3f),
                label = { Text(stringResource(R.string.taxi_plate_number)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
    }
}

@Composable
private fun TypeStep(ui: ReportUi, vm: ReportViewModel) {
    Text(stringResource(if (ui.positive) R.string.report_type_title_positive else R.string.report_type_title),
        style = MaterialTheme.typography.headlineSmall)
    ui.typesError?.let { ErrorCard(it, onRetry = vm::loadTypes) }
    if (ui.types.isEmpty() && ui.typesError == null) Text(stringResource(R.string.common_loading))
    ui.shownTypes.forEach { t ->
        val selected = ui.draft.incidentType == t.code
        Card(
            modifier = Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { vm.edit { it.copy(incidentType = t.code) } },
            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Tokens.Ink else MaterialTheme.colorScheme.outline),
            colors = CardDefaults.cardColors(containerColor = if (selected) Tokens.Taxi.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(typeColor(t))
                    Text(t.label ?: t.code ?: "", style = MaterialTheme.typography.titleMedium)
                }
                t.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
    if (ui.showErrors && ui.typeMissing) Text(stringResource(R.string.report_type_required), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun WhereStep(ui: ReportUi, vm: ReportViewModel) {
    val context = LocalContext.current
    val lang = AppLanguage.current()
    val locale = Locale.forLanguageTag(lang)
    var pickingPin by remember { mutableStateOf(false) }
    val d = ui.draft

    Text(stringResource(R.string.report_where_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.report_when), style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = {
            DatePickerDialog(context, { _, y, m, day -> vm.edit { it.copy(occurredAt = it.occurredAt.withYear(y).withMonth(m + 1).withDayOfMonth(day)) } },
                d.occurredAt.year, d.occurredAt.monthValue - 1, d.occurredAt.dayOfMonth,
            ).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
        }, modifier = Modifier.weight(1f)) { Text(d.occurredAt.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))) }
        OutlinedButton(onClick = {
            TimePickerDialog(context, { _, h, min -> vm.edit { it.copy(occurredAt = it.occurredAt.withHour(h).withMinute(min)) } },
                d.occurredAt.hour, d.occurredAt.minute, DateFormat.is24HourFormat(context)).show()
        }, modifier = Modifier.weight(1f)) { Text(d.occurredAt.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))) }
    }
    if (ui.whenInFuture) Text(stringResource(R.string.report_when_future), color = MaterialTheme.colorScheme.error)

    Text(stringResource(R.string.report_place), style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Mode.entries.forEachIndexed { i, mode ->
            SegmentedButton(selected = d.mode == mode, onClick = { vm.edit { it.copy(mode = mode) } },
                shape = SegmentedButtonDefaults.itemShape(i, Mode.entries.size)) { Text(stringResource(modeLabel(mode)), maxLines = 1) }
        }
    }
    Text(stringResource(modeHint(d.mode)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    SectionCard {
        if (d.mode == Mode.AREA) {
            AreaPicker(d.area) { area -> vm.edit { it.copy(area = area) } }
        } else {
            if (d.hasPoint) {
                val shown = if (d.mode == Mode.APPROXIMATE) "%.3f, %.3f".format(Locale.ROOT, snap(d.lat!!), snap(d.lon!!))
                else "%.5f, %.5f".format(Locale.ROOT, d.lat!!, d.lon!!)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Text(shown, style = MaterialTheme.typography.titleMedium) }
            } else {
                Text(stringResource(R.string.pin_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(colors = taxiButton(), onClick = { pickingPin = true }) {
                    Icon(Icons.Default.Map, null)
                    Text(stringResource(R.string.report_place), Modifier.padding(start = 8.dp))
                }
                if (d.hasPoint) TextButton(onClick = { vm.edit { it.copy(lat = null, lon = null) } }) { Text(stringResource(R.string.pin_remove)) }
            }
        }
    }
    if (pickingPin) {
        PinPickerDialog(
            initial = if (d.hasPoint) LatLng(d.lat!!, d.lon!!) else null,
            onPick = { p -> vm.edit { it.copy(lat = p.latitude, lon = p.longitude) }; pickingPin = false },
            onDismiss = { pickingPin = false },
        )
    }
}

@Composable
private fun SendStep(ui: ReportUi, vm: ReportViewModel) {
    val lang = AppLanguage.current()
    val d = ui.draft
    Text(stringResource(R.string.report_details_title), style = MaterialTheme.typography.headlineSmall)
    OutlinedTextField(
        value = d.description, onValueChange = { v -> vm.edit { it.copy(description = v.take(1000)) } },
        label = { Text(stringResource(R.string.report_details_label) + if (ui.needsDescription) "" else " (" + stringResource(R.string.common_optional) + ")") },
        isError = ui.showErrors && ui.descriptionMissing, minLines = 4, modifier = Modifier.fillMaxWidth(),
        supportingText = { Text(stringResource(R.string.report_details_hint) + " · ${d.description.length}/1000") },
    )
    if (ui.showErrors && ui.descriptionMissing) Text(stringResource(R.string.report_details_required), color = MaterialTheme.colorScheme.error)
    DictationButton(lang) { said ->
        vm.edit { it.copy(description = listOf(it.description.trimEnd(), said).filter(String::isNotEmpty).joinToString(" ").take(1000)) }
    }

    SectionCard {
        Text(stringResource(R.string.report_summary), style = MaterialTheme.typography.titleMedium)
        LabelValue(stringResource(R.string.report_type_title), ui.types.firstOrNull { it.code == d.incidentType }?.label ?: "—")
        if (d.plate.isNotEmpty()) LabelValue(stringResource(R.string.taxi_plate), d.plate)
        if (d.taxiNumber.isNotBlank()) LabelValue(stringResource(R.string.taxi_number), d.taxiNumber)
        LabelValue(stringResource(R.string.card_when),
            d.occurredAt.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.forLanguageTag(lang))))
        LabelValue(stringResource(R.string.card_where), when {
            d.mode == Mode.AREA && d.area != null -> d.area.name(lang)
            d.mode != Mode.AREA && d.hasPoint -> stringResource(modeLabel(d.mode))
            else -> stringResource(R.string.pin_none)
        })
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(if (vm.signedIn) R.string.report_linked else R.string.report_anonymous), style = MaterialTheme.typography.bodySmall)
    }
    EvidencePicker(ui, vm)
    if (ui.showErrors && ui.attachmentProblem) Text(stringResource(R.string.evidence_fix), color = MaterialTheme.colorScheme.error)
    ui.error?.let { ErrorCard(it) }
}

@Composable
private fun Done(positive: Boolean, published: Boolean, area: String?, masked: Boolean, signedIn: Boolean,
                 summary: ReportSummary?, onAnother: () -> Unit, onLeave: () -> Unit, onEmergency: () -> Unit, onRights: () -> Unit,
                 evidence: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Icon(Icons.Default.CheckCircle, null, tint = if (positive) Tokens.Good else Tokens.Success, modifier = Modifier.size(56.dp))
        Text(stringResource(if (positive) R.string.report_done_title_positive else R.string.report_done_title),
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(stringResource(when {
            !published -> R.string.report_done_pending
            positive -> R.string.report_done_published_positive
            else -> R.string.report_done_published
        }), textAlign = TextAlign.Center)
        area?.let { Text(stringResource(R.string.report_done_area, it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (masked) {
            // the server removed contact data from the description (Phase 8)
            // the text keeps the default colour: orange on white is below 4.5:1
            Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Shield, null, tint = Tokens.Warning)
                Text(stringResource(R.string.report_done_masked), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(stringResource(if (signedIn) R.string.report_linked else R.string.report_anonymous), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        evidence()
        Button(colors = taxiButton(), onClick = onLeave) {
            Text(stringResource(if (positive) R.string.report_done_home else R.string.report_done_map))
        }
        OutlinedButton(onClick = onAnother) { Text(stringResource(R.string.report_done_another)) }
        summary?.let { SaveSummary(it) }
        if (!positive) {
            Text(stringResource(R.string.report_done_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onEmergency) { Text(stringResource(R.string.help_emergency)) }
                TextButton(onClick = onRights) { Text(stringResource(R.string.help_rights)) }
            }
        }
    }
}

@Composable
private fun Queued(evidenceDropped: Boolean, onAnother: () -> Unit, onMap: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Icon(Icons.Default.CloudUpload, null, tint = Tokens.Warning, modifier = Modifier.size(56.dp))
        Text(stringResource(R.string.report_queued_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(stringResource(R.string.report_queued_body), textAlign = TextAlign.Center)
        // the upload right comes with the server's answer: files can't wait in the outbox
        if (evidenceDropped) Text(stringResource(R.string.evidence_offline), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall)
        Button(colors = taxiButton(), onClick = onMap) { Text(stringResource(R.string.report_done_map)) }
        OutlinedButton(onClick = onAnother) { Text(stringResource(R.string.report_done_another)) }
    }
}

fun modeLabel(mode: Mode) = when (mode) {
    Mode.APPROXIMATE -> R.string.mode_APPROXIMATE
    Mode.EXACT -> R.string.mode_EXACT
    Mode.AREA -> R.string.mode_AREA
}

private fun modeHint(mode: Mode) = when (mode) {
    Mode.APPROXIMATE -> R.string.mode_hint_APPROXIMATE
    Mode.EXACT -> R.string.mode_hint_EXACT
    Mode.AREA -> R.string.mode_hint_AREA
}

/** Writes the PDF summary where the user picks (the system file picker): the app keeps no copy. */
@Composable
private fun SaveSummary(summary: ReportSummary) {
    val context = LocalContext.current
    val lang = AppLanguage.current()
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<Boolean?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { ReportSummaryPdf.write(context, summary, lang, it) }
                }.isSuccess
            }
        }
    }
    OutlinedButton(onClick = { create.launch(ReportSummaryPdf.fileName(summary)) }) {
        Icon(Icons.Default.Download, null)
        Text(stringResource(R.string.summary_save), Modifier.padding(start = 8.dp))
    }
    Text(stringResource(R.string.summary_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    saved?.let {
        Text(stringResource(if (it) R.string.summary_saved else R.string.summary_failed),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
    }
}
