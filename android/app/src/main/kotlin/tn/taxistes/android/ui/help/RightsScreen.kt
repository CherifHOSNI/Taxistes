package tn.taxistes.android.ui.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tn.taxistes.android.R
import tn.taxistes.android.net.ApiError
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.SectionCard
import tn.taxistes.android.ui.common.container
import tn.taxistes.api.models.RightsDto
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** General information served by the backend (fixable without a release); the last copy is shown while offline. */
@Composable
fun RightsScreen(onBack: () -> Unit, onEmergency: () -> Unit) {
    val c = container()
    val lang = AppLanguage.current()
    var rights by remember(lang) { mutableStateOf(c.rights.cached()) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(lang, attempt) {
        error = null
        runCatching { c.rights.refresh() }
            .onSuccess { rights = it }
            .onFailure {
                if (it is ApiError && it.status == 404) rights = null
                // offline with a saved copy: the copy is enough
                if (rights == null || it !is ApiError || !it.offline) error = it
            }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
        val r = rights
        val unavailable = (error as? ApiError)?.status == 404
        Text(r?.title ?: stringResource(R.string.help_rights), style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        when {
            r != null -> RightsBody(r, lang)
            unavailable -> SectionCard { Text(stringResource(R.string.rights_unavailable)) }
            error != null -> ErrorCard(error!!, onRetry = { attempt++ })
            else -> Text(stringResource(R.string.common_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onEmergency) { Text(stringResource(R.string.rights_to_emergency)) }
    }
}

@Composable
private fun RightsBody(r: RightsDto, lang: String) {
    if (r.provisional == true) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7), contentColor = Color(0xFF78350F))) {
            Text(stringResource(R.string.rights_provisional), Modifier.padding(16.dp))
        }
    }
    r.intro?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    r.sections.orEmpty().forEach { section ->
        SectionCard {
            Text(section.title.orEmpty(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            section.paragraphs.orEmpty().forEach { Text(it) }
        }
    }
    r.updatedOn?.let { date ->
        val formatted = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(lang)))
        Text(stringResource(R.string.rights_updated, formatted), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
