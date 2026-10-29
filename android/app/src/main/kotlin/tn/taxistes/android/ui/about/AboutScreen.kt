package tn.taxistes.android.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tn.taxistes.android.BuildConfig
import tn.taxistes.android.R
import tn.taxistes.android.ui.common.SectionCard

/** Privacy promises, the Play Integrity note (§9.10) and the data attributions the licences require. */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
        Text(stringResource(R.string.about_title), style = MaterialTheme.typography.headlineSmall)
        SectionCard { Text(stringResource(R.string.about_body)) }
        SectionCard { Text(stringResource(R.string.about_integrity)) }
        SectionCard {
            Text(stringResource(R.string.about_attribution_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.about_attribution))
        }
        Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
