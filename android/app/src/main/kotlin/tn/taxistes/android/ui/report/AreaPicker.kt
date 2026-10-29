package tn.taxistes.android.ui.report

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tn.taxistes.android.R
import tn.taxistes.android.geo.Area
import tn.taxistes.android.geo.AreaIndex
import tn.taxistes.android.geo.Level
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.common.OneFix
import tn.taxistes.android.ui.common.container

/**
 * AREA mode: pick a délégation, municipalité or quartier by name, by browsing, or from a GPS fix that is
 * resolved on the phone (the fix itself is never sent; only the code of the area the reporter picks).
 */
@Composable
fun AreaPicker(selected: Area?, onSelect: (Area?) -> Unit) {
    val c = container()
    val index by c.gazetteer.index.collectAsState()
    LaunchedEffect(Unit) { c.gazetteer.load() }
    val lang = AppLanguage.current()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var browsing by remember { mutableStateOf<String?>(null) } // parent code while drilling down
    var fromPosition by remember { mutableStateOf<List<Area>?>(null) }
    val outside = stringResource(R.string.area_outside)
    val unavailable = stringResource(R.string.location_unavailable)
    val denied = stringResource(R.string.location_denied)

    fun locate(idx: AreaIndex) = scope.launch {
        val fix = OneFix.current(context)
        if (fix == null) {
            Toast.makeText(context, unavailable, Toast.LENGTH_LONG).show()
            return@launch
        }
        val p = idx.locate(fix.longitude, fix.latitude)
        // finest first; the reporter may prefer a coarser one
        val choices = listOfNotNull(p.area, p.municipality, p.delegation, p.governorate).distinctBy { it.code }
        if (choices.isEmpty()) Toast.makeText(context, outside, Toast.LENGTH_LONG).show()
        fromPosition = choices
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) index?.let(::locate) else Toast.makeText(context, denied, Toast.LENGTH_LONG).show()
    }

    if (selected != null) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(selected.name(lang), style = MaterialTheme.typography.titleMedium)
                Text(context(selected, index, lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { onSelect(null) }) { Text(stringResource(R.string.area_change)) }
        }
        return
    }
    val idx = index ?: run {
        Text(stringResource(R.string.common_loading))
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query, onValueChange = { query = it; browsing = null },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text(stringResource(R.string.area_search_hint)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(onClick = { if (OneFix.granted(context)) locate(idx) else permission.launch(OneFix.PERMISSIONS) },
            modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.MyLocation, null)
            Text(stringResource(R.string.area_from_position), Modifier.padding(start = 8.dp))
        }
        Text(stringResource(R.string.area_from_position_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)

        val rows: List<Area> = when {
            fromPosition != null -> fromPosition!!
            query.trim().length >= 2 -> idx.search(query, limit = 12)
            browsing != null -> idx.childrenOf(browsing!!).sortedBy { it.name(lang) }
            else -> idx.all(Level.GOVERNORATE).sortedBy { it.name(lang) }
        }
        if (query.trim().length >= 2 && rows.isEmpty()) {
            Text(stringResource(R.string.area_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (fromPosition == null && query.isBlank()) {
            Text(stringResource(R.string.area_browse), style = MaterialTheme.typography.labelLarge)
        }
        browsing?.let { code ->
            idx[code]?.let { parent ->
                AreaRow(parent, idx, lang, pickLabel = stringResource(R.string.area_pick_this, parent.name(lang)), onPick = onSelect, onOpen = null)
            }
        }
        rows.forEach { area ->
            val drill = fromPosition == null && query.isBlank() && idx.childrenOf(area.code).isNotEmpty()
            AreaRow(area, idx, lang, pickLabel = null, onPick = onSelect, onOpen = if (drill) ({ browsing = area.code }) else null)
        }
    }
}

@Composable
private fun AreaRow(area: Area, index: AreaIndex, lang: String, pickLabel: String?, onPick: (Area) -> Unit, onOpen: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clickable { if (onOpen != null) onOpen() else onPick(area) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(pickLabel ?: area.name(lang), style = MaterialTheme.typography.bodyLarge)
            Text(context(area, index, lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onOpen != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
    HorizontalDivider()
}

/** "Quartier · Ariana Ville" style context line. */
@Composable
private fun context(area: Area, index: AreaIndex?, lang: String): String {
    val level = stringResource(levelLabel(area.level))
    val parent = index?.get(area.parent)?.name(lang)
    return if (parent != null) "$level · $parent" else level
}

fun levelLabel(level: Level) = when (level) {
    Level.GOVERNORATE -> R.string.level_GOVERNORATE
    Level.DELEGATION -> R.string.level_DELEGATION
    Level.MUNICIPALITY -> R.string.level_MUNICIPALITY
    Level.SECTOR -> R.string.level_SECTOR
    Level.NEIGHBOURHOOD -> R.string.level_NEIGHBOURHOOD
}
