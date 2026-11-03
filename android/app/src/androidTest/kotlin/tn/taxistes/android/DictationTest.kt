package tn.taxistes.android

import android.os.Build
import android.speech.SpeechRecognizer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import tn.taxistes.android.ui.report.Dictation

/** Dictation is offered only where an on-device recognizer exists, and asks for the app language. */
@RunWith(AndroidJUnit4::class)
class DictationTest {

    @Test
    fun availableOnlyWithAnOnDeviceRecognizer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val onDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        assertEquals(onDevice, Dictation.available(context))
        println("on-device recognizer on this device: $onDevice")
    }

    @Test
    fun recognitionLocaleFollowsTheAppLanguage() {
        assertEquals("fr-FR", Dictation.locale("fr"))
        assertEquals("ar-TN", Dictation.locale("ar-TN"))
        assertEquals("en-US", Dictation.locale("en"))
    }
}
