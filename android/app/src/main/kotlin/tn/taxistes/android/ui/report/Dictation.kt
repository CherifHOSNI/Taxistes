package tn.taxistes.android.ui.report

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import tn.taxistes.android.R

/**
 * Dictation of the description with the phone's on-device recognizer only (Android 12+): the audio never leaves
 * the phone. Where no on-device recognizer exists, there is no button, never a fallback to an online service.
 */
object Dictation {
    fun available(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    /** Recognition locale for the app language; Tunisian asks for `ar-TN` and the phone falls back as it can. */
    fun locale(language: String): String = when {
        language.startsWith("ar") -> "ar-TN"
        language.startsWith("fr") -> "fr-FR"
        else -> "en-US"
    }
}

private enum class DictationState { IDLE, LISTENING, NOTHING_HEARD, LANGUAGE_UNAVAILABLE, NO_PERMISSION, FAILED }

@Composable
fun DictationButton(language: String, onText: (String) -> Unit) {
    val context = LocalContext.current
    if (!remember { Dictation.available(context) }) return

    var state by remember { mutableStateOf(DictationState.IDLE) }
    var partial by remember { mutableStateOf("") }
    val recognizer = remember {
        // checked by Dictation.available above
        @Suppress("NewApi")
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    }
    DisposableEffect(recognizer) {
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle) {
                results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
                    ?.let(onText)
                partial = ""
                state = DictationState.IDLE
            }

            override fun onPartialResults(results: Bundle) {
                partial = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            }

            override fun onError(error: Int) {
                partial = ""
                state = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> DictationState.NOTHING_HEARD
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                        DictationState.LANGUAGE_UNAVAILABLE
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> DictationState.NO_PERMISSION
                    SpeechRecognizer.ERROR_CLIENT -> DictationState.IDLE // stopped by the user
                    else -> DictationState.FAILED
                }
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose { recognizer.destroy() }
    }

    fun start() {
        state = DictationState.LISTENING
        recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Dictation.locale(language))
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        })
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else state = DictationState.NO_PERMISSION
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val listening = state == DictationState.LISTENING
        OutlinedButton(onClick = {
            when {
                listening -> recognizer.stopListening()
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> start()
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }) {
            Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic, null)
            Text(stringResource(if (listening) R.string.dictation_stop else R.string.dictation_start), Modifier.padding(start = 8.dp))
        }
        val status = when (state) {
            DictationState.IDLE -> stringResource(R.string.dictation_hint)
            DictationState.LISTENING -> partial.ifEmpty { stringResource(R.string.dictation_listening) }
            DictationState.NOTHING_HEARD -> stringResource(R.string.dictation_nothing)
            DictationState.LANGUAGE_UNAVAILABLE -> stringResource(R.string.dictation_language)
            DictationState.NO_PERMISSION -> stringResource(R.string.dictation_permission)
            DictationState.FAILED -> stringResource(R.string.dictation_failed)
        }
        Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
