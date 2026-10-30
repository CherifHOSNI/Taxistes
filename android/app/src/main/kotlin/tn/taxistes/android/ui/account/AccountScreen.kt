package tn.taxistes.android.ui.account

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
fun AccountScreen(onAbout: () -> Unit) {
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
    SectionCard {
        Text(stringResource(R.string.account_signed_in_as), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(s.me?.pseudonym ?: "…", style = MaterialTheme.typography.titleLarge)
    }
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

@Composable
private fun OwnReportRow(r: OwnReportDto, typeLabel: String?, lang: String, onWithdraw: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(typeLabel ?: r.incidentType.orEmpty(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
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
