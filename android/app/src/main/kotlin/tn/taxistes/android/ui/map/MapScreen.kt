package tn.taxistes.android.ui.map

import tn.taxistes.android.data.isPositive
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.expressions.Expression.color
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.has
import org.maplibre.android.style.expressions.Expression.heatmapDensity
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.match
import org.maplibre.android.style.expressions.Expression.not
import org.maplibre.android.style.expressions.Expression.rgba
import org.maplibre.android.style.expressions.Expression.step
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.toNumber
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.HeatmapLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.heatmapColor
import org.maplibre.android.style.layers.PropertyFactory.heatmapIntensity
import org.maplibre.android.style.layers.PropertyFactory.heatmapRadius
import org.maplibre.android.style.layers.PropertyFactory.heatmapWeight
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textOptional
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.PropertyFactory.visibility
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import tn.taxistes.android.R
import tn.taxistes.android.ui.common.Dot
import tn.taxistes.android.ui.common.ErrorCard
import tn.taxistes.android.ui.common.MapLibreView
import tn.taxistes.android.ui.common.container
import tn.taxistes.android.ui.theme.Tokens
import java.util.UUID

private const val POINTS = "reports"
private const val HEAT = "heat"
private const val AREAS = "areas"
private const val POIS = "pois"

/** Kinds of the points-of-interest layer and their dot colour (distinct from the severity scale), as on the web. */
private val POI_KINDS = listOf(
    "AIRPORT" to "#1B1F2A", "TRAIN_STATION" to "#0369A1", "BUS_STATION" to "#7C3AED",
    "FERRY_TERMINAL" to "#0F766E", "TAXI_RANK" to "#A16207",
)

@Composable
fun MapScreen(onSearch: () -> Unit, onReport: () -> Unit, onOpenReport: (UUID) -> Unit, onStats: (String) -> Unit = {}) {
    val c = container()
    val vm: MapViewModel = viewModel { MapViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    var map by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    var tappedArea by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        MapLibreView(Modifier.fillMaxSize(), initialCamera = vm.camera) { m, style ->
            addLayers(style, state.types.associate { (it.code ?: "") to (it.severity ?: 3) })
            addPoiLayers(style)
            m.addOnCameraIdleListener {
                vm.camera = m.cameraPosition
                vm.onViewport(m.viewport())
            }
            m.addOnMapClickListener { latLng ->
                val p = m.projection.toScreenLocation(latLng)
                m.queryRenderedFeatures(p, "$POINTS-clusters").firstOrNull()?.let {
                    m.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, m.cameraPosition.zoom + 2))
                    return@addOnMapClickListener true
                }
                m.queryRenderedFeatures(p, "$POINTS-points").firstOrNull()?.getStringProperty("id")?.let {
                    onOpenReport(UUID.fromString(it))
                    return@addOnMapClickListener true
                }
                m.queryRenderedFeatures(p, "$AREAS-fill").firstOrNull()?.let {
                    tappedArea = "${it.getStringProperty("name")}|${it.getNumberProperty("count")}|${it.getStringProperty("code")}"
                    return@addOnMapClickListener true
                }
                tappedArea = null
                false
            }
            map = m to style
            vm.onViewport(m.viewport())
        }

        LaunchedEffect(map, state.geoJson, state.layer) {
            val (_, style) = map ?: return@LaunchedEffect
            showLayer(style, state.layer)
            val id = when (state.layer) {
                MapLayer.POINTS -> POINTS
                MapLayer.HEAT -> HEAT
                MapLayer.AREAS -> AREAS
            }
            style.getSourceAs<GeoJsonSource>(id)?.setGeoJson(state.geoJson ?: EMPTY)
        }
        LaunchedEffect(map, state.showPois, state.poisJson) {
            val (_, style) = map ?: return@LaunchedEffect
            listOf("$POIS-dots", "$POIS-labels").forEach {
                style.getLayer(it)?.setProperties(visibility(if (state.showPois) Property.VISIBLE else Property.NONE))
            }
            state.poisJson?.let { style.getSourceAs<GeoJsonSource>(POIS)?.setGeoJson(it) }
        }
        LaunchedEffect(map, state.types) {
            val (_, style) = map ?: return@LaunchedEffect
            (style.getLayer("$POINTS-points") as? CircleLayer)?.setProperties(circleColor(severityColor(state.types.associate { (it.code ?: "") to (it.severity ?: 3) })))
        }

        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(onClick = onSearch, shape = RoundedCornerShape(28.dp), shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.map_search_hint), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp))
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.type == null, onClick = { vm.setType(null) }, label = { Text(stringResource(R.string.map_all_types)) }, colors = overMap())
                // praise is not on the incident map
                state.types.filterNot { it.isPositive }.forEach { t ->
                    FilterChip(selected = state.type == t.code, onClick = { vm.setType(t.code) }, label = { Text(t.label ?: t.code ?: "") }, colors = overMap())
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Period.entries.forEach { p ->
                    FilterChip(selected = state.period == p, onClick = { vm.setPeriod(p) }, label = { Text(stringResource(p.label())) }, colors = overMap())
                }
                FilterChip(selected = state.showPois, onClick = vm::togglePois, label = { Text(stringResource(R.string.map_pois)) },
                    leadingIcon = { Icon(Icons.Default.Place, contentDescription = null) }, colors = overMap())
            }
            if (state.showPois) PoiLegend()
            state.error?.let { ErrorCard(it, onRetry = vm::reload) }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            tappedArea?.let { tapped ->
                val (name, count, code) = tapped.split("|")
                Surface(shape = RoundedCornerShape(12.dp), shadowElevation = 4.dp) {
                    val n = count.toDoubleOrNull()?.toInt() ?: 0
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(pluralStringResource(R.plurals.map_area_count, n, name, n))
                        TextButton(onClick = { onStats(code) }) { Text(stringResource(R.string.map_area_stats)) }
                    }
                }
            }
            ExtendedFloatingActionButton(
                onClick = onReport,
                containerColor = Tokens.Taxi,
                contentColor = Tokens.Ink,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.map_report_cta)) },
            )
            Surface(shape = RoundedCornerShape(12.dp), shadowElevation = 4.dp) {
                SingleChoiceSegmentedButtonRow(Modifier.padding(4.dp)) {
                    MapLayer.entries.forEachIndexed { i, layer ->
                        SegmentedButton(
                            selected = state.layer == layer,
                            onClick = { tappedArea = null; vm.setLayer(layer) },
                            shape = SegmentedButtonDefaults.itemShape(i, MapLayer.entries.size),
                        ) { Text(stringResource(layer.label())) }
                    }
                }
            }
        }
    }
}

/** Chips drawn over the map need an opaque background to stay readable. */
@Composable
private fun overMap() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surface,
    selectedContainerColor = Tokens.Taxi,
    selectedLabelColor = Tokens.Ink,
)

private const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

private fun MapLibreMap.viewport(): Viewport {
    val b = projection.visibleRegion.latLngBounds
    return Viewport(b.longitudeWest, b.latitudeSouth, b.longitudeEast, b.latitudeNorth, cameraPosition.zoom)
}

private fun Period.label() = when (this) {
    Period.WEEK -> R.string.map_period_week
    Period.MONTH -> R.string.map_period_month
    Period.YEAR -> R.string.map_period_year
    Period.ALL -> R.string.map_period_all
}

private fun MapLayer.label() = when (this) {
    MapLayer.POINTS -> R.string.map_layer_points
    MapLayer.HEAT -> R.string.map_layer_heat
    MapLayer.AREAS -> R.string.map_layer_areas
}

/** Severity colour of each incident type, as in `mockups/_shared/tokens.md`. */
private fun severityColor(severities: Map<String, Int>): Expression {
    if (severities.isEmpty()) return literal(Tokens.SeverityHex[2])
    val stops = severities.flatMap { (code, level) -> listOf(literal(code), literal(Tokens.SeverityHex[(level - 1).coerceIn(0, 4)])) }
    // match(input, label1, output1, …, fallback): the fallback comes last
    return match(get("incidentType"), *stops.toTypedArray(), literal(Tokens.SeverityHex[2]))
}

@Composable
private fun PoiLegend() {
    Surface(shape = RoundedCornerShape(12.dp), shadowElevation = 2.dp) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                POI_KINDS.forEach { (kind, color) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Dot(Color(android.graphics.Color.parseColor(color)), 10)
                        Text(stringResource(poiLabel(kind)), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text(stringResource(R.string.map_pois_hint), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun poiLabel(kind: String) = when (kind) {
    "AIRPORT" -> R.string.poi_AIRPORT
    "TRAIN_STATION" -> R.string.poi_TRAIN_STATION
    "BUS_STATION" -> R.string.poi_BUS_STATION
    "FERRY_TERMINAL" -> R.string.poi_FERRY_TERMINAL
    else -> R.string.poi_TAXI_RANK
}

private fun addLayers(style: Style, severities: Map<String, Int>) {
    style.addSource(GeoJsonSource(POINTS, EMPTY, GeoJsonOptions().withCluster(true).withClusterRadius(48).withClusterMaxZoom(15)))
    style.addSource(GeoJsonSource(HEAT, EMPTY))
    style.addSource(GeoJsonSource(AREAS, EMPTY))

    style.addLayer(FillLayer("$AREAS-fill", AREAS).withProperties(
        fillColor(interpolate(linear(), toNumber(get("count")),
            stop(1, rgba(255, 199, 39, 0.35)), stop(10, rgba(249, 115, 22, 0.5)), stop(50, rgba(220, 38, 38, 0.6)))),
        fillOpacity(0.9f),
    ))
    style.addLayer(LineLayer("$AREAS-line", AREAS).withProperties(lineColor("#1B1F2A"), lineWidth(0.6f)))

    style.addLayer(HeatmapLayer("$HEAT-layer", HEAT).withProperties(
        heatmapWeight(interpolate(linear(), toNumber(get("count")), stop(0, 0), stop(20, 1))),
        heatmapIntensity(interpolate(linear(), zoom(), stop(5, 1), stop(15, 3))),
        heatmapRadius(interpolate(linear(), zoom(), stop(5, 12), stop(15, 30))),
        heatmapColor(interpolate(linear(), heatmapDensity(),
            stop(0, rgba(0, 0, 0, 0)), stop(0.3, rgba(255, 199, 39, 0.6)), stop(0.6, rgba(249, 115, 22, 0.8)), stop(1, rgba(220, 38, 38, 0.9)))),
    ))

    style.addLayer(CircleLayer("$POINTS-clusters", POINTS).withFilter(has("point_count")).withProperties(
        circleColor(Tokens.SeverityHex[4]),
        circleRadius(step(get("point_count"), literal(16), stop(10, 20), stop(50, 26))),
        circleStrokeColor("#FFFFFF"),
        circleStrokeWidth(2f),
    ))
    style.addLayer(SymbolLayer("$POINTS-count", POINTS).withFilter(has("point_count")).withProperties(
        textField(Expression.toString(get("point_count_abbreviated"))),
        textSize(13f),
        textFont(arrayOf("Noto Sans Bold")), // a font stack the tile style serves (MapLibre's default is not)
        textColor("#FFFFFF"),
        textAllowOverlap(true),
    ))
    style.addLayer(CircleLayer("$POINTS-points", POINTS).withFilter(not(has("point_count"))).withProperties(
        circleColor(severityColor(severities)),
        circleRadius(8f),
        circleStrokeColor("#FFFFFF"),
        circleStrokeWidth(2f),
    ))
}

/** Points of interest, under the reports, labelled from street zoom on; hidden until asked for. */
private fun addPoiLayers(style: Style) {
    style.addSource(GeoJsonSource(POIS, EMPTY))
    val colors = POI_KINDS.map { (kind, hex) -> stop(kind, color(android.graphics.Color.parseColor(hex))) }
    style.addLayerBelow(CircleLayer("$POIS-dots", POIS).withProperties(
        circleColor(match(get("kind"), color(android.graphics.Color.parseColor("#4B5563")), *colors.toTypedArray())),
        circleRadius(interpolate(linear(), zoom(), stop(6, 3f), stop(13, 7f))),
        circleStrokeColor("#FFFFFF"), circleStrokeWidth(1.5f), visibility(Property.NONE),
    ), "$HEAT-layer")
    style.addLayer(SymbolLayer("$POIS-labels", POIS).withProperties(
        textField(get("name")), textSize(12f), textOffset(arrayOf(0f, 1.1f)), textAnchor(Property.TEXT_ANCHOR_TOP),
        textOptional(true), textColor("#1B1F2A"), textHaloColor("#FFFFFF"), textHaloWidth(1.5f), visibility(Property.NONE),
    ).apply { minZoom = 12f })
}

private fun showLayer(style: Style, layer: MapLayer) {
    fun set(id: String, on: Boolean) = style.getLayer(id)?.setProperties(visibility(if (on) Property.VISIBLE else Property.NONE))
    listOf("$POINTS-clusters", "$POINTS-count", "$POINTS-points").forEach { set(it, layer == MapLayer.POINTS) }
    set("$HEAT-layer", layer == MapLayer.HEAT)
    listOf("$AREAS-fill", "$AREAS-line").forEach { set(it, layer == MapLayer.AREAS) }
}

