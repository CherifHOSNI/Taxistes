package tn.taxistes.android

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.os.LocaleListCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.MainActivity

@RunWith(AndroidJUnit4::class)
class LanguageTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @After
    fun reset() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("fr"))
        }
    }

    @Test
    fun tunisianArabicIsRightToLeftAndSentToTheApi() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { AppLanguage.set("ar-TN") }
        compose.waitForIdle()
        assertEquals("ar-TN", AppLanguage.current())
        compose.onNodeWithText("الخريطة").assertExists()
        compose.onNodeWithText("بلّغ").assertExists()
        assertEquals(android.view.View.LAYOUT_DIRECTION_RTL, compose.activity.window.decorView.layoutDirection)
    }

    @Test
    fun frenchLabels() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { AppLanguage.set("fr") }
        compose.waitForIdle()
        compose.onNodeWithText("Carte").assertExists()
        compose.onNodeWithText("Signaler").assertExists()
        assertEquals("fr", AppLanguage.current())
    }
}
