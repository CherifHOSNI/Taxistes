package tn.taxistes.android.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.maplibre.android.camera.CameraPosition
import tn.taxistes.android.AppContainer
import tn.taxistes.android.geo.Level
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.api.apis.ReportsApi
import tn.taxistes.api.models.IncidentTypeDto
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import tn.taxistes.api.models.Poi

enum class MapLayer { POINTS, HEAT, AREAS }

enum class Period(val days: Long?) { WEEK(7), MONTH(30), YEAR(365), ALL(null) }

data class Viewport(val west: Double, val south: Double, val east: Double, val north: Double, val zoom: Double) {
    val bbox: String get() = listOf(west, south, east, north).joinToString(",") { String.format(Locale.ROOT, "%.5f", it) }
}

data class MapState(
    val types: List<IncidentTypeDto> = emptyList(),
    val type: String? = null,
    val period: Period = Period.YEAR,
    val layer: MapLayer = MapLayer.POINTS,
    /** GeoJSON ready for MapLibre, for the active layer. */
    val geoJson: String? = null,
    val error: Throwable? = null,
    /** The points-of-interest layer (Phase 10), off until asked for. */
    val showPois: Boolean = false,
    val poisJson: String? = null,
)

class MapViewModel(private val c: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(MapState())
    val state: StateFlow<MapState> = _state.asStateFlow()
    private var viewport: Viewport? = null

    /**
     * The view the user left: this model outlives the map tab (its back stack entry is saved when another tab
     * opens), so coming back to the map, after a report card or a taxi search, lands on the same place and zoom.
     */
    var camera: CameraPosition? = null
    private var job: Job? = null

    init {
        viewModelScope.launch { runCatching { c.incidentTypes.get() }.onSuccess { t -> _state.update { it.copy(types = t) } } }
    }

    fun setType(code: String?) = change { it.copy(type = code) }
    fun setPeriod(period: Period) = change { it.copy(period = period) }
    fun setLayer(layer: MapLayer) = change { it.copy(layer = layer, geoJson = null) }

    private var poisLanguage: String? = null

    /** Airports, stations and taxi ranks, fetched once per language when first shown. */
    fun togglePois() {
        val show = !_state.value.showPois
        _state.update { it.copy(showPois = show) }
        val lang = AppLanguage.current()
        if (!show || poisLanguage == lang) return
        poisLanguage = lang
        viewModelScope.launch {
            runCatching { call { c.areasApi.pois() } }
                .onSuccess { bundle -> _state.update { it.copy(poisJson = poiGeoJson(bundle.pois.orEmpty())) } }
                .onFailure { e -> poisLanguage = null; _state.update { it.copy(error = e) } }
        }
    }

    private fun poiGeoJson(pois: List<Poi>): String = buildJsonObject {
        put("type", "FeatureCollection")
        putJsonArray("features") {
            pois.filter { it.lat != null && it.lon != null }.forEach { p ->
                addJsonObject {
                    put("type", "Feature")
                    putJsonObject("geometry") {
                        put("type", "Point")
                        putJsonArray("coordinates") { add(p.lon); add(p.lat) }
                    }
                    putJsonObject("properties") {
                        put("kind", p.kind?.value)
                        put("name", p.name)
                    }
                }
            }
        }
    }.toString()

    fun onViewport(v: Viewport) {
        viewport = v
        reload()
    }

    fun reload() {
        val v = viewport ?: return
        val s = _state.value
        job?.cancel()
        job = viewModelScope.launch {
            try {
                val json = when (s.layer) {
                    MapLayer.POINTS -> points(v, s)
                    MapLayer.HEAT -> heat(v, s)
                    MapLayer.AREAS -> areas(v, s)
                }
                _state.update { it.copy(geoJson = json, error = null) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(error = e) }
            }
        }
    }

    private fun change(f: (MapState) -> MapState) {
        _state.update(f)
        reload()
    }

    private fun since(s: MapState): OffsetDateTime? = s.period.days?.let { OffsetDateTime.now(ZoneOffset.UTC).minusDays(it) }

    /** Raw GeoJSON straight into MapLibre: no need to decode and re-encode the features. */
    private suspend fun points(v: Viewport, s: MapState): String = withContext(Dispatchers.IO) {
        val url = (c.baseUrl + "api/v1/reports").toHttpUrl().newBuilder()
            .addQueryParameter("bbox", v.bbox)
            .addQueryParameter("limit", "2000")
            .apply { since(s)?.let { addQueryParameter("since", it.toString()) } }
            .apply { s.type?.let { addQueryParameter("types", it) } }
            .build()
        c.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw tn.taxistes.android.net.ApiError(r.code, null)
            r.body.string()
        }
    }

    private suspend fun heat(v: Viewport, s: MapState): String {
        val cells = call { c.reportsApi.heatmap(v.bbox, v.zoom.toInt().coerceIn(0, 20), since(s), s.type?.let(::listOf)) }.cells.orEmpty()
        return featureCollection(cells.map { cell ->
            """{"type":"Feature","geometry":{"type":"Point","coordinates":[${cell.lon},${cell.lat}]},"properties":{"count":${cell.count}}}"""
        })
    }

    /** Délégations when zoomed out, municipalities when zoomed in; polygons come from the on-device bundle. */
    private suspend fun areas(v: Viewport, s: MapState): String {
        val level = if (v.zoom < 10.5) Level.DELEGATION else Level.MUNICIPALITY
        val apiLevel = if (level == Level.DELEGATION) ReportsApi.LevelAreaStats.DELEGATION else ReportsApi.LevelAreaStats.MUNICIPALITY
        val stats = call { c.reportsApi.areaStats(apiLevel, v.bbox, since(s), s.type?.let(::listOf)) }.areas.orEmpty()
        val index = c.gazetteer.load()
        return withContext(Dispatchers.Default) {
            featureCollection(stats.mapNotNull { stat ->
                val area = index[stat.code] ?: return@mapNotNull null
                val polygons = area.polygons ?: return@mapNotNull null
                val coordinates = polygons.joinToString(",", "[", "]") { rings ->
                    rings.joinToString(",", "[", "]") { ring ->
                        (0 until ring.size / 2).joinToString(",", "[", "]") { "[${ring[2 * it]},${ring[2 * it + 1]}]" }
                    }
                }
                val name = (stat.name ?: "").replace("\\", "").replace("\"", "'")
                """{"type":"Feature","geometry":{"type":"MultiPolygon","coordinates":$coordinates},"properties":{"code":"${stat.code}","name":"$name","count":${stat.count ?: 0}}}"""
            })
        }
    }

    private fun featureCollection(features: List<String>) =
        features.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}")
}
