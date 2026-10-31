package tn.taxistes.android.ui.help

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import tn.taxistes.android.R
import tn.taxistes.android.ui.common.SectionCard
import tn.taxistes.android.ui.theme.Tokens

/** Tunisian emergency services, built into the app so the screen works offline. */
enum class EmergencyNumber(val number: String, val label: Int, val hint: Int) {
    POLICE("197", R.string.emergency_police, R.string.emergency_police_when),
    NATIONAL_GUARD("193", R.string.emergency_national_guard, R.string.emergency_national_guard_when),
    SAMU("190", R.string.emergency_samu, R.string.emergency_samu_when),
    CIVIL_PROTECTION("198", R.string.emergency_civil_protection, R.string.emergency_civil_protection_when),
}

/** A tap opens the dialer with the number filled in (no CALL_PHONE permission): calling stays the user's choice. */
@Composable
fun EmergencyScreen(onBack: () -> Unit, onRights: () -> Unit, onReport: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
        Text(stringResource(R.string.emergency_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.emergency_lead), color = MaterialTheme.colorScheme.onSurfaceVariant)

        EmergencyNumber.entries.forEach { service ->
            val label = stringResource(service.label)
            val hint = stringResource(service.hint)
            Card(
                modifier = Modifier.fillMaxWidth()
                    .clickable(role = Role.Button) {
                        try {
                            context.startActivity(Intent(Intent.ACTION_DIAL, "tel:${service.number}".toUri()))
                        } catch (_: ActivityNotFoundException) {
                            // a tablet without telephony: the number stays readable on screen
                        }
                    }
                    .semantics(mergeDescendants = true) { contentDescription = "${service.number}, $label. $hint" },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(2.dp, Tokens.Danger),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(service.number, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Tokens.Danger,
                        modifier = Modifier.widthIn(min = 64.dp))
                    Column(Modifier.weight(1f)) {
                        Text(label, fontWeight = FontWeight.SemiBold)
                        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.Call, null, tint = Tokens.Danger)
                }
            }
        }
        Text(stringResource(R.string.emergency_offline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionCard {
            Text(stringResource(R.string.emergency_safety_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            listOf(R.string.emergency_safety_get_out, R.string.emergency_safety_note, R.string.emergency_safety_share).forEach {
                Text("• " + stringResource(it))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onRights) { Text(stringResource(R.string.help_rights)) }
            OutlinedButton(onClick = onReport) { Text(stringResource(R.string.emergency_to_report)) }
        }
    }
}
