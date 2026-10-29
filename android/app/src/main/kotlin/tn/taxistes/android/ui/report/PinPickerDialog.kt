package tn.taxistes.android.ui.report

import tn.taxistes.android.ui.theme.taxiButton
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import tn.taxistes.android.R
import tn.taxistes.android.ui.common.MapLibreView
import tn.taxistes.android.ui.common.OneFix
import tn.taxistes.android.ui.theme.Tokens

/**
 * Full-screen map with a fixed centre pin: the reporter moves the map under the pin. The point stays on
 * the phone until the report is sent.
 */
@Composable
fun PinPickerDialog(initial: LatLng?, onPick: (LatLng) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val denied = stringResource(R.string.location_denied)
    val unavailable = stringResource(R.string.location_unavailable)

    fun locate() = scope.launch {
        val fix = OneFix.current(context)
        if (fix == null) Toast.makeText(context, unavailable, Toast.LENGTH_LONG).show()
        else map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(fix.latitude, fix.longitude), 16.0))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) locate() else Toast.makeText(context, denied, Toast.LENGTH_LONG).show()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                MapLibreView(Modifier.fillMaxSize(), initialZoom = if (initial != null) 16.0 else 12.0) { m, _ ->
                    initial?.let { m.moveCamera(CameraUpdateFactory.newLatLngZoom(it, 16.0)) }
                    map = m
                }
                Icon(Icons.Default.Place, contentDescription = null, tint = Tokens.Ink,
                    modifier = Modifier.align(Alignment.Center).size(44.dp).offset(y = (-22).dp))
                Row(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(24.dp), shadowElevation = 4.dp) {
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.common_close)) }
                    }
                    Surface(shape = RoundedCornerShape(12.dp), shadowElevation = 4.dp, modifier = Modifier.padding(start = 12.dp)) {
                        Text(stringResource(R.string.pin_hint), Modifier.padding(12.dp))
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { if (OneFix.granted(context)) locate() else permission.launch(OneFix.PERMISSIONS) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Icon(Icons.Default.MyLocation, null)
                        Text(stringResource(R.string.use_my_position), Modifier.padding(start = 8.dp))
                    }
                    Button(colors = taxiButton(), onClick = { map?.cameraPosition?.target?.let(onPick) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pin_set))
                    }
                }
            }
        }
    }
}
