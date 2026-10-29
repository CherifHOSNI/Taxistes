package tn.taxistes.android.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * The three app languages. The in-app choice goes through per-app locales (backported below Android 13 by
 * AppCompat); the API gets the matching content language in `Accept-Language`.
 */
object AppLanguage {
    val ALL = listOf("fr", "ar-TN", "en")

    /** `en`, `fr` or `ar-TN`, like the server's `SupportedLocales.contentLocale`. */
    fun current(): String {
        val locale = AppCompatDelegate.getApplicationLocales()[0] ?: Locale.getDefault()
        return when (locale.language) {
            "fr" -> "fr"
            "ar" -> "ar-TN"
            else -> "en"
        }
    }

    fun set(tag: String) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    }

    /** Whether the user picked a language in the app (otherwise the first screen asks). */
    fun chosen(): Boolean = !AppCompatDelegate.getApplicationLocales().isEmpty
}
