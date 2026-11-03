package tn.taxistes.android.ui.common

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import tn.taxistes.android.BuildConfig
import tn.taxistes.android.ui.AppLanguage

/** Greater Tunis: where most taxis are. */
val TUNIS = LatLng(36.81, 10.18)

/**
 * A MapLibre map following the composition's lifecycle. [onReady] runs once the style is loaded; the
 * tile style is the only third-party request the app makes (TODO.md: self-host it before launch).
 */
@Composable
fun MapLibreView(
    modifier: Modifier = Modifier,
    initialZoom: Double = 10.5,
    /** Where to open instead of Greater Tunis, e.g. the view the user left. */
    initialCamera: CameraPosition? = null,
    onReady: (MapLibreMap, Style) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapView(context, MapLibreMapOptions.createFromAttributes(context).apply {
            camera(initialCamera ?: CameraPosition.Builder().target(TUNIS).zoom(initialZoom).build())
            attributionEnabled(true)
            logoEnabled(false)
            compassEnabled(false)
        }).apply {
            onCreate(Bundle())
            getMapAsync { map ->
                map.uiSettings.isRotateGesturesEnabled = false
                map.uiSettings.isTiltGesturesEnabled = false
                map.setStyle(Style.Builder().fromUri(mapStyleUrl(BuildConfig.MAP_STYLE_URL, AppLanguage.current()))) { style -> onReady(map, style) }
            }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}

/** `{lang}` in the style URL becomes `fr`, `ar` or `en`: the self-hosted styles (infra/tiles) have one per language. */
fun mapStyleUrl(template: String, appLanguage: String): String =
    template.replace("{lang}", appLanguage.substringBefore('-'))
