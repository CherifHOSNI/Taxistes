package tn.taxistes.android.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class MapStyleTest {

    @Test
    fun selfHostedStylesFollowTheLanguage() {
        val template = "https://taxistes.tn/tiles/styles/{lang}.json"
        assertEquals("https://taxistes.tn/tiles/styles/ar.json", mapStyleUrl(template, "ar-TN"))
        assertEquals("https://taxistes.tn/tiles/styles/fr.json", mapStyleUrl(template, "fr"))
        assertEquals("https://taxistes.tn/tiles/styles/en.json", mapStyleUrl(template, "en"))
    }

    @Test
    fun aStyleWithoutPlaceholderIsKept() {
        val url = "https://tiles.openfreemap.org/styles/liberty"
        assertEquals(url, mapStyleUrl(url, "ar-TN"))
    }
}
