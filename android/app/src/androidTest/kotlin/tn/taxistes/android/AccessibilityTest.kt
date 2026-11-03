package tn.taxistes.android

import android.view.View
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResultUtils.matchesViews
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import com.google.android.apps.common.testing.accessibility.framework.uielement.ViewHierarchyElement
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import org.hamcrest.Description
import org.hamcrest.CoreMatchers.anyOf
import org.hamcrest.TypeSafeMatcher
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.android.ui.MainActivity

/**
 * Accessibility Test Framework checks (Phase 8) on every tab, the help screens (Phase 9) and the statistics (Phase 10), in French and in Tunisian
 * (right to left): touch target size, content descriptions, contrast, duplicate labels. Every click also runs
 * them. No backend needed: screens that fail to load still have to be accessible.
 */
@RunWith(AndroidJUnit4::class)
class AccessibilityTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    /** The base map is drawn by MapLibre: its logo and attribution buttons are not ours to fix. */
    private object InMapLibre : TypeSafeMatcher<View>() {
        override fun describeTo(description: Description) {
            description.appendText("a MapLibre view")
        }

        override fun matchesSafely(view: View): Boolean =
            generateSequence(view) { it.parent as? View }.any { it.javaClass.name.startsWith("org.maplibre") }
    }

    /**
     * Results WCAG does not count: a disabled control (the search button before anything is typed), and a chip
     * scrolled almost out of view, whose few visible pixels give no usable contrast estimate.
     */
    private object Exempt : TypeSafeMatcher<AccessibilityViewCheckResult>() {
        override fun describeTo(description: Description) {
            description.appendText("a disabled or scrolled-out element")
        }

        override fun matchesSafely(result: AccessibilityViewCheckResult): Boolean {
            val element = result.element ?: return false
            // the text of a disabled button is enabled itself: look at the ancestors too
            var node: ViewHierarchyElement? = element
            while (node != null) {
                if (!node.isEnabled) return true
                node = node.parentView
            }
            return element.boundsInScreen.width < 8
        }
    }

    @Before
    fun enableChecks() {
        compose.enableAccessibilityChecks(
            AccessibilityValidator().setRunChecksFromRootView(true)
                // contrast below 4.5:1 is only a warning for ATF; WCAG AA makes it a failure
                .setThrowExceptionFor(AccessibilityCheckResultType.WARNING)
                .setSuppressingResultMatcher(anyOf(matchesViews(InMapLibre), Exempt)),
        )
    }

    private fun everyTab(lang: String, tabs: List<String>) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { AppLanguage.set(lang) }
        compose.waitForIdle()
        compose.onRoot().tryPerformAccessibilityChecks()
        for (tab in tabs) {
            try {
                compose.onNodeWithText(tab).performClick()
                compose.waitForIdle()
                compose.onRoot().tryPerformAccessibilityChecks()
            } catch (e: Throwable) {
                throw AssertionError("tab \"$tab\" ($lang)", e)
            }
        }
    }

    @Test
    fun everyTabInFrench() = everyTab("fr", listOf("Carte", "Signaler", "Taxis", "Compte", "Accueil", "Quand ont lieu les problèmes ?", "Accueil", "Urgence", "Vos droits"))

    @Test
    fun everyTabInTunisian() = everyTab("ar-TN", listOf("الخريطة", "بلّغ", "التاكسيات", "الحساب", "الرئيسية", "وقتاش يصيرو المشاكل؟", "الرئيسية", "طوارئ", "حقوقك"))
}
