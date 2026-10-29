package tn.taxistes.android.geo

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class Level { GOVERNORATE, DELEGATION, MUNICIPALITY, SECTOR, NEIGHBOURHOOD }

/** One gazetteer entry from `GET /areas/bundle`. Polygons are GeoJSON MultiPolygon coordinates, [lon, lat]. */
class Area(
    val code: String,
    val level: Level,
    val parent: String?,
    val governorate: String?,
    val delegation: String?,
    val municipality: String?,
    val nameEn: String,
    val nameFr: String,
    val nameAr: String,
    val centroidLon: Double,
    val centroidLat: Double,
    val bbox: DoubleArray?,
    val polygons: List<List<DoubleArray>>?, // polygon → rings → flat [lon0, lat0, lon1, lat1, …]
) {
    /** Planar area in square degrees, like PostGIS `ST_Area` on SRID 4326: the tie-break between overlaps. */
    val planarArea: Double = polygons?.sumOf { rings ->
        rings.foldIndexed(0.0) { i, acc, ring -> if (i == 0) acc + shoelace(ring) else acc - shoelace(ring) }
    } ?: 0.0

    internal val searchKey: String = searchKey("$nameEn $nameFr $nameAr")

    fun name(language: String): String = when (language) {
        "fr" -> nameFr
        "ar-TN" -> nameAr
        else -> nameEn
    }

    fun contains(lon: Double, lat: Double): Boolean {
        val box = bbox ?: return false
        if (lon < box[0] || lat < box[1] || lon > box[2] || lat > box[3]) return false
        return polygons!!.any { rings -> inRing(rings[0], lon, lat) && rings.drop(1).none { inRing(it, lon, lat) } }
    }
}

/** Where a point sits: the finest area plus its governorate, délégation and municipality (each may be null). */
data class Placement(val area: Area?, val governorate: Area?, val delegation: Area?, val municipality: Area?) {
    companion object {
        val NONE = Placement(null, null, null, null)
    }
}

/**
 * The on-device gazetteer. [locate] follows the server's `AreaLocator` rule for rule (documented on
 * `GET /areas/bundle`), so a GPS fix resolves to the same area on the phone and on the server, and AREA
 * reports can be placed without sending coordinates.
 */
class AreaIndex(val version: String, areas: List<Area>) {

    private val byCode: Map<String, Area> = areas.associateBy { it.code }
    private val byLevel: Map<Level, List<Area>> = areas.groupBy { it.level }
    private val children: Map<String, List<Area>> = areas.filter { it.parent != null }.groupBy { it.parent!! }

    operator fun get(code: String?): Area? = code?.let(byCode::get)

    fun all(level: Level): List<Area> = byLevel[level].orEmpty()

    fun childrenOf(code: String): List<Area> = children[code].orEmpty()

    fun locate(lon: Double, lat: Double): Placement {
        val delegation = smallestContaining(Level.DELEGATION, lon, lat)
        val governorate = this[delegation?.governorate]
        val municipality = smallestContaining(Level.MUNICIPALITY, lon, lat)
        val neighbourhood = smallestContaining(Level.NEIGHBOURHOOD, lon, lat)
            ?: municipality?.let { nearestPointNeighbourhood(it, lon, lat) }
        val finest = neighbourhood ?: municipality ?: delegation ?: governorate ?: return Placement.NONE
        return Placement(finest, governorate, delegation, municipality)
    }

    /** Ancestors of a picked area, derived like the server's `AreaLocator.of`. */
    fun placementOf(area: Area): Placement = Placement(
        area,
        if (area.level == Level.GOVERNORATE) area else this[area.governorate],
        if (area.level == Level.DELEGATION) area else this[area.delegation],
        if (area.level == Level.MUNICIPALITY) area else this[area.municipality],
    )

    /**
     * Typeahead in the three languages, ignoring accents, Arabic letter variants and tashkeel. Names that
     * start with the query come first, then names containing it; coarser levels first on ties.
     */
    fun search(query: String, limit: Int = 20): List<Area> {
        val q = searchKey(query)
        if (q.length < 2) return emptyList()
        return byCode.values.asSequence()
            .filter { it.level != Level.SECTOR }
            .mapNotNull { area ->
                val key = area.searchKey
                when {
                    key.startsWith(q) -> 0 to area
                    key.contains(" $q") -> 1 to area
                    key.contains(q) -> 2 to area
                    else -> null
                }
            }
            .sortedWith(compareBy<Pair<Int, Area>> { it.first }.thenBy { it.second.level.ordinal }.thenBy { it.second.code })
            .take(limit)
            .map { it.second }
            .toList()
    }

    private fun smallestContaining(level: Level, lon: Double, lat: Double): Area? =
        all(level).filter { it.contains(lon, lat) }
            .minWithOrNull(compareBy<Area> { it.planarArea }.thenBy { it.code })

    private fun nearestPointNeighbourhood(municipality: Area, lon: Double, lat: Double): Area? =
        all(Level.NEIGHBOURHOOD).asSequence()
            .filter { it.polygons == null && it.municipality == municipality.code }
            .map { it to sphereDistance(lon, lat, it.centroidLon, it.centroidLat) }
            .filter { it.second <= NEIGHBOURHOOD_MAX_METRES }
            .minWithOrNull(compareBy<Pair<Area, Double>> { it.second }.thenBy { it.first.code })
            ?.first

    companion object {
        const val NEIGHBOURHOOD_MAX_METRES = 1500.0

        /** PostGIS `ST_DistanceSphere` radius for SRID 4326 (the WGS84 mean radius). */
        const val EARTH_RADIUS_METRES = 6371008.771414968

        fun sphereDistance(lon1: Double, lat1: Double, lon2: Double, lat2: Double): Double {
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val h = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * EARTH_RADIUS_METRES * asin(min(1.0, sqrt(h)))
        }
    }
}

/** Same folding as the server's `taxistes_search_key` (V5 migration). */
internal fun searchKey(text: String): String {
    val folded = text
        .replace(Regex("[أإآٱ]"), "ا").replace('ة', 'ه').replace('ى', 'ي').replace("ـ", "")
    return Normalizer.normalize(folded, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "") // Latin accents and Arabic tashkeel alike
        .lowercase()
        .replace(Regex("[\\s'’`.,-]+"), " ")
        .trim()
}

private fun shoelace(ring: DoubleArray): Double {
    var sum = 0.0
    var i = 0
    while (i + 3 < ring.size) {
        sum += ring[i] * ring[i + 3] - ring[i + 2] * ring[i + 1]
        i += 2
    }
    return abs(sum) / 2
}

/** Even-odd ray casting on a closed ring of flat [lon, lat] pairs. */
private fun inRing(ring: DoubleArray, lon: Double, lat: Double): Boolean {
    var inside = false
    val n = ring.size / 2
    var j = n - 1
    for (i in 0 until n) {
        val xi = ring[2 * i]
        val yi = ring[2 * i + 1]
        val xj = ring[2 * j]
        val yj = ring[2 * j + 1]
        if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) inside = !inside
        j = i
    }
    return inside
}
