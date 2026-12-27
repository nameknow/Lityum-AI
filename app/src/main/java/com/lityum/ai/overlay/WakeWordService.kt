package com.lityum.ai.overlay

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lityum.ai.AppContainer
import com.lityum.ai.R
import com.lityum.ai.data.WakeWordEngineMode
import com.lityum.ai.data.WakeWordOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class WakeWordService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var destroyed = false
    private var restartScheduled = false
    private var lastTriggerMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _statusText.value = "Durduruldu (Mikrofon izni yok)"
            stopSelf()
            return
        }
        startForegroundWakeNotification()
        _isRunning.value = true
        updateEngineStatus()
        scheduleListen(200L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        updateEngineStatus()
        return START_STICKY
    }

    override fun onDestroy() {
        destroyed = true
        _isRunning.value = false
        _statusText.value = "Kapali"
        mainHandler.removeCallbacksAndMessages(null)
        destroyRecognizer()
        super.onDestroy()
    }

    private fun updateEngineStatus() {
        val storage = AppContainer.getInstance(this).storage
        val settings = storage.settings.value
        val sherpaReady = storage.kwsModelDir.listFiles()?.any { it.name.endsWith(".onnx") } == true
        _statusText.value = when {
            settings.wakeWordEngineMode == WakeWordEngineMode.SHERPA_ONNX && !sherpaReady ->
                "Dinliyor: \"${settings.wakeWord.phrase}\" (ONNX yok, sistem cevrimdisi yedek aktif)"
            settings.wakeWordEngineMode == WakeWordEngineMode.SHERPA_ONNX ->
                "Dinliyor: \"${settings.wakeWord.phrase}\" (Sherpa-ONNX hazir; sistem yedek aktif)"
            else ->
                "Dinliyor: \"${settings.wakeWord.phrase}\" (Sistem cevrimdisi)"
        }
    }

    private fun scheduleListen(delayMs: Long) {
        if (destroyed || restartScheduled) return
        restartScheduled = true
        mainHandler.postDelayed({
            restartScheduled = false
            startListenCycle()
        }, delayMs)
    }

    private fun startListenCycle() {
        if (destroyed) return
        if (FloatingOverlayService.isRunning.value) {
            scheduleListen(1500L)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            _statusText.value = "Cihazda ses tanima servisi yok"
            scheduleListen(4000L)
            return
        }
        destroyRecognizer()
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onError(error: Int) {
                val backoff = when (error) {
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1400L
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        _statusText.value = "Mikrofon izni eksik"
                        stopSelf()
                        return
                    }
                    else -> 650L
                }
                scheduleListen(backoff)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                checkCandidates(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
            }

            override fun onResults(results: Bundle?) {
                checkCandidates(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                scheduleListen(350L)
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { sr.startListening(intent) }.onFailure { scheduleListen(1500L) }
    }

    private fun checkCandidates(candidates: List<String>?) {
        if (candidates.isNullOrEmpty() || FloatingOverlayService.isRunning.value) return
        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 3500L) return

        val wakeOption = AppContainer.getInstance(this).storage.settings.value.wakeWord
        val variants = variantsFor(wakeOption)
        val matched = candidates.any { raw ->
            val normalized = raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9\\s]"), " ")
            variants.any { normalized.contains(it) }
        }
        if (matched && Settings.canDrawOverlays(this)) {
            lastTriggerMs = now
            destroyRecognizer()
            FloatingOverlayService.start(this, autoStartVoice = true)
            scheduleListen(3000L)
        }
    }

    private fun variantsFor(option: WakeWordOption): List<String> = when (option) {
        WakeWordOption.LITYUM -> listOf("lityum", "lithium", "litium", "lidyum")
        WakeWordOption.AETHER -> listOf("aether", "ether", "eytir", "eter", "eather")
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun startForegroundWakeNotification() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.wake_word_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(channel)

        val stopIntent = Intent(this, WakeWordService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lityum_tile)
            .setContentTitle("Lityum AI Sesli Uyandirma")
            .setContentText("Arka planda uyandirma kelimesi dinleniyor")
            .addAction(0, "Durdur", stopPending)
            .setOngoing(true)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    companion object {
        private const val CHANNEL_ID = "lityum_wake_word_channel"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_STOP = "com.lityum.ai.wake.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _statusText = MutableStateFlow("Kapali")
        val statusText: StateFlow<String> = _statusText.asStateFlow()

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }
    }
}
