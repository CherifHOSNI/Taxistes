package tn.taxistes.android.geo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream

/**
 * The gazetteer on the phone: loaded from the last downloaded bundle, else from the copy shipped in the
 * APK (`api/gazetteer-bundle.json`), then refreshed with `If-None-Match` so a data release reaches
 * installed apps without a store update.
 */
class Gazetteer(private val context: Context, private val http: OkHttpClient, private val baseUrl: String) {

    private val _index = MutableStateFlow<AreaIndex?>(null)
    val index: StateFlow<AreaIndex?> = _index.asStateFlow()

    private val cache = File(context.filesDir, "gazetteer.json")
    private val etagFile = File(context.filesDir, "gazetteer.etag")

    suspend fun load(): AreaIndex = _index.value ?: withContext(Dispatchers.IO) {
        val index = runCatching { cache.takeIf { it.exists() }?.inputStream()?.use(::parse) }.getOrNull()
            ?: context.assets.open(ASSET).use(::parse)
        _index.value = index
        index
    }

    /** Downloads a newer bundle if the server has one. Failures are silent: the current index stays. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(baseUrl + "api/v1/areas/bundle")
                .apply { etagFile.takeIf { it.exists() }?.readText()?.let { header("If-None-Match", it) } }
                .build()
            http.newCall(request).execute().use { response ->
                if (response.code != 200) return@use
                val body = response.body.bytes()
                val index = parse(body.inputStream())
                cache.writeBytes(body)
                response.header("ETag")?.let(etagFile::writeText)
                _index.value = index
            }
        }
    }

    companion object {
        const val ASSET = "gazetteer-bundle.json"

        private val json = Json { ignoreUnknownKeys = true }

        fun parse(input: InputStream): AreaIndex {
            val bundle = json.decodeFromString(BundleJson.serializer(), input.bufferedReader().readText())
            return AreaIndex(bundle.version, bundle.areas.map { it.toArea() })
        }
    }
}

@Serializable
private class BundleJson(val version: String, val areas: List<AreaJson>)

@Serializable
private class AreaJson(
    val code: String,
    val level: Level,
    val parent: String? = null,
    val governorate: String? = null,
    val delegation: String? = null,
    val municipality: String? = null,
    val nameEn: String,
    val nameFr: String,
    val nameAr: String,
    val centroid: List<Double>,
    val bbox: List<Double>? = null,
    val polygons: List<List<List<List<Double>>>>? = null,
) {
    fun toArea() = Area(
        code, level, parent, governorate, delegation, municipality, nameEn, nameFr, nameAr,
        centroid[0], centroid[1], bbox?.toDoubleArray(),
        polygons?.map { rings -> rings.map { ring -> DoubleArray(ring.size * 2) { ring[it / 2][it % 2] } } },
    )
}
