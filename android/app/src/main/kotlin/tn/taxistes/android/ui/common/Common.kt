package tn.taxistes.android.ui.common

import androidx.compose.foundation.shape.RoundedCornerShape
import tn.taxistes.android.ui.theme.Tokens
import tn.taxistes.android.data.isPositive
import tn.taxistes.api.models.IncidentTypeDto
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tn.taxistes.android.AppContainer
import tn.taxistes.android.R
import tn.taxistes.android.TaxistesApp
import tn.taxistes.android.net.ApiError
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("no container") }

@Composable
fun container(): AppContainer = (LocalContext.current.applicationContext as TaxistesApp).container

/** The server's translated `detail` when there is one, else a generic message. */
@Composable
fun errorText(error: Throwable): String = when {
    error is ApiError && error.offline -> stringResource(R.string.error_offline)
    error is ApiError && !error.problem?.detail.isNullOrBlank() -> error.problem!!.detail!!
    else -> stringResource(R.string.error_generic)
}

@Composable
fun ErrorCard(error: Throwable, onRetry: (() -> Unit)? = null) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(errorText(error), color = MaterialTheme.colorScheme.onErrorContainer)
            if (onRetry != null) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
            }
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = CardDefaults.outlinedCardBorder(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
fun Dot(color: Color, size: Int = 12) {
    Spacer(Modifier.size(size.dp).background(color, CircleShape))
}

@Composable
fun LabelValue(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

fun formatDateTime(value: OffsetDateTime?, language: String): String =
    value?.atZoneSameInstant(java.time.ZoneId.systemDefault())
        ?.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.forLanguageTag(language)))
        ?: "—"

fun formatDate(value: OffsetDateTime?, language: String): String =
    value?.atZoneSameInstant(java.time.ZoneId.systemDefault())
        ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.forLanguageTag(language)))
        ?: "—"

/** Blue for praise, the severity scale for problems. */
fun typeColor(type: IncidentTypeDto?): Color = if (type?.isPositive == true) Tokens.Good else Tokens.severity(type?.severity)

/** "Low / Medium / High reliability" of a report (`LOW`, `MEDIUM`, `HIGH` from the API). */
@Composable
fun ReliabilityChip(level: String?) {
    val (label, color) = when (level) {
        "HIGH" -> R.string.reliability_HIGH to Tokens.Success
        "MEDIUM" -> R.string.reliability_MEDIUM to Tokens.Warning
        "LOW" -> R.string.reliability_LOW to Tokens.Muted
        else -> return
    }
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = Tokens.textOn(color),
        modifier = Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp))
}

/** "Taxi", "Taxi collectif" or "Louage", for a `VehicleKind` value of the API. */
fun vehicleLabel(kind: String?): Int = when (kind) {
    "COLLECTIVE" -> R.string.vehicle_COLLECTIVE
    "LOUAGE" -> R.string.vehicle_LOUAGE
    else -> R.string.vehicle_TAXI
}
