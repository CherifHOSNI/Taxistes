package tn.taxistes.android.geo

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * The phone must place a GPS fix exactly where the server would (plan §9.8): every point of the fixture
 * exported by the backend's `GazetteerExportIT` is resolved again on the same bundle.
 */
class AreaIndexParityTest {

    @Serializable
    class Case(
        val lon: Double,
        val lat: Double,
        val area: String? = null,
        val governorate: String? = null,
        val delegation: String? = null,
        val municipality: String? = null,
    )

    @Serializable
    class Fixture(val version: String, val cases: List<Case>)

    companion object {
        lateinit var index: AreaIndex
        lateinit var fixture: Fixture

        @BeforeClass
        @JvmStatic
        fun load() {
            index = File("../../api/gazetteer-bundle.json").inputStream().use(Gazetteer::parse)
            fixture = Json.decodeFromString(Fixture.serializer(), File("../../api/area-lookup-fixture.json").readText())
        }
    }

    @Test
    fun fixtureMatchesTheBundle() {
        assertEquals(fixture.version, index.version)
    }

    @Test
    fun everyPointResolvesLikeOnTheServer() {
        val mismatches = fixture.cases.mapNotNull { c ->
            val p = index.locate(c.lon, c.lat)
            val got = listOf(p.area?.code, p.governorate?.code, p.delegation?.code, p.municipality?.code)
            val want = listOf(c.area, c.governorate, c.delegation, c.municipality)
            if (got == want) null else "(${c.lon}, ${c.lat}): server $want, phone $got"
        }
        assertTrue("${mismatches.size}/${fixture.cases.size} differ:\n" + mismatches.take(20).joinToString("\n"), mismatches.isEmpty())
    }

    @Test
    fun aQuartierPickInheritsItsAncestors() {
        val menzah6 = index["OSM-N1164941677"]!!
        val p = index.placementOf(menzah6)
        assertEquals("TN-12", p.governorate?.code)
        assertEquals("TN-12-51", p.delegation?.code)
        assertEquals("OSM-R7209680", p.municipality?.code)
    }

    @Test
    fun searchIgnoresAccentsAndArabicVariants() {
        assertEquals("OSM-N1164941677", index.search("menzah 6").first().code)
        assertEquals("TN-31", index.search("beja").first().code)
        assertEquals("TN-12", index.search("اريانه").first().code)
        assertTrue(index.search("a").isEmpty())
    }
}
