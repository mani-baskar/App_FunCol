package com.example.platform

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SpeechReadinessState(val label: String) {
    READY("On-device speech ready"),
    UNAVAILABLE("On-device speech unavailable on this device"),
    PERMISSION_REQUIRED("Microphone permission required on tap")
}

data class SpeechSessionUiState(
    val isListening: Boolean = false,
    val readiness: SpeechReadinessState = SpeechReadinessState.UNAVAILABLE,
    val partialTranscript: String = "",
    val errorMessage: String? = null
)

/**
 * Strictly on-device SpeechRecognizer wrapper (spec §5 & T10).
 * - Uses createOnDeviceSpeechRecognizer on API 31+.
 * - Never silently routes audio online when offline speech pack is unavailable.
 * - Stops immediately when leaving screen and never persists raw audio.
 */
class OnDeviceSpeechController(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private val _state = MutableStateFlow(SpeechSessionUiState(readiness = checkReadiness()))
    val state: StateFlow<SpeechSessionUiState> = _state.asStateFlow()

    fun checkReadiness(): SpeechReadinessState {
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val onDeviceSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        } else {
            false
        }
        return when {
            !onDeviceSupported -> SpeechReadinessState.UNAVAILABLE
            !hasMic -> SpeechReadinessState.PERMISSION_REQUIRED
            else -> SpeechReadinessState.READY
        }
    }

    fun refreshReadiness() {
        _state.value = _state.value.copy(readiness = checkReadiness())
    }

    fun startListening(languageTag: String, onFinalTranscript: (String) -> Unit) {
        stop()
        val readiness = checkReadiness()
        _state.value = _state.value.copy(readiness = readiness, errorMessage = null)
        if (readiness != SpeechReadinessState.READY) {
            _state.value = _state.value.copy(
                errorMessage = if (readiness == SpeechReadinessState.UNAVAILABLE) {
                    "On-device speech pack is unavailable. FunCol will not send audio online; use keyboard entry or download offline speech pack in Android Settings."
                } else {
                    "Allow microphone permission to dictate."
                }
            )
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val sr = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()
        if (sr == null) {
            _state.value = _state.value.copy(
                readiness = SpeechReadinessState.UNAVAILABLE,
                errorMessage = "On-device speech recognizer could not start. Use keyboard entry."
            )
            return
        }
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = _state.value.copy(isListening = true, errorMessage = null, partialTranscript = "")
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                _state.value = _state.value.copy(isListening = false)
            }
            override fun onError(error: Int) {
                _state.value = _state.value.copy(
                    isListening = false,
                    errorMessage = "Did not catch speech (code $error). Try again or type manually."
                )
            }
            override fun onResults(results: Bundle?) {
                val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                _state.value = _state.value.copy(isListening = false, partialTranscript = best)
                if (best.isNotBlank()) onFinalTranscript(best)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                _state.value = _state.value.copy(partialTranscript = partial)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching {
            sr.startListening(intent)
        }.onFailure {
            _state.value = _state.value.copy(
                isListening = false,
                errorMessage = "Could not start on-device dictation. Keyboard entry remains ready."
            )
        }
    }

    fun stop() {
        runCatching {
            recognizer?.stopListening()
            recognizer?.destroy()
        }
        recognizer = null
        _state.value = _state.value.copy(isListening = false)
    }
}
