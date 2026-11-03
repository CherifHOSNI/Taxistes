package tn.taxistes.android.ui.account

import tn.taxistes.api.models.MeResponse
import tn.taxistes.api.models.IdentityDocumentRequest
import tn.taxistes.android.ui.common.ReliabilityChip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import tn.taxistes.android.ui.theme.taxiButton
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import tn.taxistes.android.R
import tn.taxistes.android.identity.Session
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.SectionCard
import tn.taxistes.android.ui.common.container
import tn.taxistes.android.ui.common.formatDate
import tn.taxistes.android.ui.common.formatDateTime
import tn.taxistes.android.ui.theme.Tokens
import tn.taxistes.api.models.OwnReportDto
import java.util.UUID

@Composable
fun AccountScreen(onAbout: () -> Unit, onRights: () -> Unit) {
    val c = container()
    val vm: AccountViewModel = viewModel { AccountViewModel(c) }
    val session by vm.session.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = AppLanguage.current()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.account_title), style = MaterialTheme.typography.headlineSmall)
        ui.error?.let { ErrorCard(it) }
        when (val s = session) {
            Session.State.SignedOut -> SignedOut(ui.busy, vm::register, vm::recover)
            is Session.State.SignedIn -> SignedIn(s, ui, lang, vm)
        }
        LanguagePicker()
        TextButton(onClick = onAbout) { Text(stringResource(R.string.account_about)) }
        TextButton(onClick = onRights) { Text(stringResource(R.string.help_rights)) }
    }

    ui.newCode?.takeIf { it.isNotBlank() }?.let { code -> RecoveryCodeDialog(code, vm::codeShown) }
}

@Composable
private fun SignedOut(busy: Boolean, onRegister: () -> Unit, onRecover: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    SectionCard {
        Text(stringResource(R.string.account_lead))
        Button(colors = taxiButton(), onClick = onRegister, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.account_create)) }
    }
    SectionCard {
        Text(stringResource(R.string.account_recover_title), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(code, { code = it.uppercase().take(64) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.account_recovery_code)) })
        OutlinedButton(onClick = { onRecover(code) }, enabled = !busy && code.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.account_recover))
        }
    }
}

@Composable
private fun SignedIn(s: Session.State.SignedIn, ui: AccountUi, lang: String, vm: AccountViewModel) {
    var confirmWithdraw by remember { mutableStateOf<UUID?>(null) }
    var confirmErase by remember { mutableStateOf(false) }
    PseudonymSection(s.me, ui.busy, vm)
    ReliabilitySection(s.me, ui, lang, vm)
    SectionCard {
        Text(stringResource(R.string.account_my_reports), style = MaterialTheme.typography.titleMedium)
        if (ui.reports.isEmpty()) Text(stringResource(R.string.account_no_reports), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ui.reports.forEach { r -> OwnReportRow(r, ui.typeLabels[r.incidentType], lang) { confirmWithdraw = r.id } }
    }
    SectionCard {
        Text(stringResource(R.string.account_devices), style = MaterialTheme.typography.titleMedium)
        ui.devices.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (d.current == true) stringResource(R.string.account_this_device) else d.platform?.value.orEmpty())
                    Text(formatDate(d.lastUsedAt ?: d.createdAt, lang), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (d.current != true) TextButton(onClick = { d.id?.let(vm::revoke) }) { Text(stringResource(R.string.account_revoke)) }
            }
        }
        OutlinedButton(onClick = vm::newRecoveryCode, enabled = !ui.busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.account_new_code))
        }
        OutlinedButton(onClick = vm::signOut, enabled = !ui.busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.account_sign_out))
        }
        TextButton(onClick = { confirmErase = true }, colors = ButtonDefaults.textButtonColors(contentColor = Tokens.Danger)) {
            Text(stringResource(R.string.account_erase))
        }
    }

    confirmWithdraw?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmWithdraw = null },
            text = { Text(stringResource(R.string.account_withdraw_confirm)) },
            confirmButton = { TextButton({ vm.withdraw(id); confirmWithdraw = null }) { Text(stringResource(R.string.account_withdraw)) } },
            dismissButton = { TextButton({ confirmWithdraw = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
    if (confirmErase) {
        var alsoWithdraw by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            text = {
                Column {
                    Text(stringResource(R.string.account_erase_confirm))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(alsoWithdraw, { alsoWithdraw = it })
                        Text(stringResource(R.string.account_erase_withdraw))
                    }
                }
            },
            confirmButton = { TextButton({ vm.erase(alsoWithdraw); confirmErase = false }) { Text(stringResource(R.string.account_erase), color = Tokens.Danger) } },
            dismissButton = { TextButton({ confirmErase = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

/** The pseudonym: generated (and drawn again on demand) or chosen by the user. */
@Composable
private fun PseudonymSection(me: MeResponse?, busy: Boolean, vm: AccountViewModel) {
    var editing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    SectionCard {
        Text(stringResource(R.string.account_signed_in_as), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(me?.pseudonym ?: "…", style = MaterialTheme.typography.titleLarge)
        if (editing) {
            OutlinedTextField(name, { name = it.replace(Regex("\\s"), "_").take(24) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.account_pseudonym_label)) },
                supportingText = { Text(stringResource(R.string.account_pseudonym_hint)) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(colors = taxiButton(), onClick = { vm.choosePseudonym(name); editing = false },
                    enabled = !busy && name.trim().length >= 3) { Text(stringResource(R.string.common_save)) }
                TextButton(onClick = { editing = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { name = me?.pseudonym.orEmpty(); editing = true }, enabled = !busy) {
                    Text(stringResource(R.string.account_pseudonym_edit))
                }
                OutlinedButton(onClick = vm::drawPseudonym, enabled = !busy) { Text(stringResource(R.string.account_pseudonym_draw)) }
            }
            if (me?.customPseudonym == true) {
                Text(stringResource(R.string.account_pseudonym_custom_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * What makes the user's reports more credible: a verified e-mail and a declared identity document. Neither is
 * ever shown to others; the public only sees each report's reliability level.
 */
@Composable
private fun ReliabilitySection(me: MeResponse?, ui: AccountUi, lang: String, vm: AccountViewModel) {
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var docType by remember { mutableStateOf(IdentityDocumentRequest.Type.CIN) }
    var docNumber by remember { mutableStateOf("") }
    SectionCard {
        Text(stringResource(R.string.account_reliability_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.account_reliability_lead), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text(stringResource(R.string.account_email_heading), style = MaterialTheme.typography.titleSmall)
        val masked = me?.recovery?.email
        when {
            masked != null -> {
                Text(stringResource(R.string.account_email_set, masked), color = Tokens.textOn(Tokens.Success))
                TextButton(onClick = vm::removeEmail, enabled = !ui.busy) { Text(stringResource(R.string.account_email_remove)) }
            }
            me?.recovery?.emailRecoveryAvailable == false ->
                Text(stringResource(R.string.account_email_unavailable), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            ui.emailPending != null -> {
                Text(stringResource(R.string.account_email_sent, ui.emailPending), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(code, { code = it.filter(Char::isLetterOrDigit).take(16) }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.account_email_code)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(colors = taxiButton(), onClick = { vm.confirmEmail(code); code = "" }, enabled = !ui.busy && code.isNotBlank()) {
                        Text(stringResource(R.string.account_email_confirm))
                    }
                    TextButton(onClick = vm::cancelEmail) { Text(stringResource(R.string.common_cancel)) }
                }
            }
            else -> {
                OutlinedTextField(email, { email = it.take(254) }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.account_email)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedButton(onClick = { vm.startEmail(email) }, enabled = !ui.busy && email.contains('@')) {
                    Text(stringResource(R.string.account_email_add))
                }
            }
        }

        Text(stringResource(R.string.account_identity_heading), style = MaterialTheme.typography.titleSmall)
        val doc = me?.identityDocument
        if (doc != null) {
            Text(stringResource(R.string.account_identity_declared, stringResource(documentLabel(doc.type?.value)),
                formatDate(doc.declaredAt, lang)), color = Tokens.textOn(Tokens.Success))
            TextButton(onClick = vm::removeIdentityDocument, enabled = !ui.busy) { Text(stringResource(R.string.account_identity_remove)) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IdentityDocumentRequest.Type.entries.filter { it.name != "unknown_default_open_api" }.forEach { t ->
                    FilterChip(selected = docType == t, onClick = { docType = t }, label = { Text(stringResource(documentLabel(t.value))) })
                }
            }
            OutlinedTextField(docNumber, { docNumber = it.take(32) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.account_identity_number)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = if (docType == IdentityDocumentRequest.Type.CIN) KeyboardType.Number else KeyboardType.Ascii))
            Text(stringResource(R.string.account_identity_privacy), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { vm.declareIdentityDocument(docType, docNumber); docNumber = "" },
                enabled = !ui.busy && docNumber.isNotBlank()) { Text(stringResource(R.string.account_identity_declare)) }
        }
        ui.error?.let { ErrorCard(it) }
    }
}

private fun documentLabel(type: String?) = if (type == "STUDENT_CARD") R.string.account_identity_STUDENT_CARD else R.string.account_identity_CIN

@Composable
private fun OwnReportRow(r: OwnReportDto, typeLabel: String?, lang: String, onWithdraw: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(typeLabel ?: r.incidentType.orEmpty(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            ReliabilityChip(r.reliability?.value)
            AssistChip({}, { Text(stringResource(statusLabel(r.status?.value))) })
        }
        Text(listOfNotNull(formatDateTime(r.occurredAt, lang), r.area?.name, r.plate, r.taxiNumber?.let { "N° $it" }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        r.description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (r.withdrawable == true) {
            TextButton(onClick = onWithdraw) { Text(stringResource(R.string.account_withdraw)) }
        } else if (r.status?.value == "PUBLISHED" || r.status?.value == "PENDING") {
            // sent more than 30 days ago: the server refuses to withdraw it
            Text(stringResource(R.string.account_withdraw_closed), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
    }
}

@Composable
private fun RecoveryCodeDialog(code: String, onDone: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = {}, // shown once: dismiss only through the button
        title = { Text(stringResource(R.string.account_code_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.account_code_body))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(code, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace)
                }
                TextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Taxistes", code))
                }) { Text(stringResource(R.string.account_code_copy)) }
            }
        },
        confirmButton = { Button(colors = taxiButton(), onClick = onDone) { Text(stringResource(R.string.account_code_done)) } },
    )
}

@Composable
fun LanguagePicker() {
    val current = AppLanguage.current()
    Text(stringResource(R.string.account_language), style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppLanguage.ALL.forEach { tag ->
            FilterChip(selected = current == tag, onClick = { AppLanguage.set(tag) }, label = { Text(stringResource(languageName(tag))) })
        }
    }
}

fun languageName(tag: String) = when (tag) {
    "fr" -> R.string.lang_fr
    "ar-TN" -> R.string.lang_ar
    else -> R.string.lang_en
}

private fun statusLabel(status: String?) = when (status) {
    "PENDING" -> R.string.status_PENDING
    "PUBLISHED" -> R.string.status_PUBLISHED
    "HIDDEN" -> R.string.status_HIDDEN
    "REMOVED" -> R.string.status_REMOVED
    else -> R.string.status_WITHDRAWN
}
