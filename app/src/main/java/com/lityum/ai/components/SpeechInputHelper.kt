package com.lityum.ai.components

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

class SpeechInputHelper(
    private val context: Context,
    private val onPartialText: (String) -> Unit,
    private val onFinalText: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    fun startListening(languageTag: String = "tr-TR") {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onError("Bu cihazda ses tanima servisi bulunamadi.")
                return@post
            }
            stopInternal()
            val instance = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = instance
            instance.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    listening = true
                    onListeningChanged(true)
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    listening = false
                    onListeningChanged(false)
                }

                override fun onError(error: Int) {
                    listening = false
                    onListeningChanged(false)
                    if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_CLIENT) {
                        onError(describeSpeechError(error))
                    }
                }

                override fun onResults(results: Bundle?) {
                    listening = false
                    onListeningChanged(false)
                    val top = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (top.isNotEmpty()) {
                        onFinalText(top)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
                        onPartialText(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            runCatching { instance.startListening(intent) }.onFailure { err ->
                listening = false
                onListeningChanged(false)
                onError(err.message ?: "Mikrofon baslatilamadi.")
            }
        }
    }

    fun stopListening() {
        mainHandler.post { stopInternal() }
    }

    fun destroy() {
        mainHandler.post {
            stopInternal()
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    private fun stopInternal() {
        if (listening) {
            runCatching { recognizer?.stopListening() }
        }
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        listening = false
        onListeningChanged(false)
    }

    private fun describeSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Ses kaydi hatasi."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon izni gerekli."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Ses tanima ag hatasi."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Ses tanima servisi mesgul."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Konusma algilanmadi."
        else -> "Ses tanima hatasi ($code)."
    }
}
