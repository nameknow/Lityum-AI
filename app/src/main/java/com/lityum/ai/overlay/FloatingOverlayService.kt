package com.lityum.ai.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lityum.ai.AppContainer
import com.lityum.ai.MainActivity
import com.lityum.ai.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FloatingOverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var lifecycleOwner: OverlayLifecycleOwner
    private lateinit var controller: OverlayController
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        lifecycleOwner = OverlayLifecycleOwner()
        controller = OverlayController(
            context = this,
            container = AppContainer.getInstance(this),
            onMinimizedChanged = { minimized -> applyWindowMode(minimized) }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        layoutParams = params

        val view = ComposeView(this).apply {
            lifecycleOwner.attachTo(this)
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    OverlayUi(
                        controller = controller,
                        onContinueInApp = { convoId -> openMainApp(convoId) },
                        onClose = { stopSelf() }
                    )
                }
            }
        }
        lifecycleOwner.onCreateAndResume()
        windowManager.addView(view, params)
        composeView = view
        _isRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (::controller.isInitialized) {
            controller.setMinimized(false)
            if (intent?.getBooleanExtra(EXTRA_AUTO_VOICE, false) == true) {
                controller.toggleVoiceInput()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        composeView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        composeView = null
        if (::controller.isInitialized) controller.destroy()
        if (::lifecycleOwner.isInitialized) lifecycleOwner.onDestroy()
        super.onDestroy()
    }

    private fun applyWindowMode(minimized: Boolean) {
        val params = layoutParams ?: return
        val view = composeView ?: return
        if (minimized) {
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.gravity = Gravity.BOTTOM or Gravity.END
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            params.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun openMainApp(conversationId: String?) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!conversationId.isNullOrBlank()) {
                putExtra(MainActivity.EXTRA_CONVERSATION_ID, conversationId)
            }
        }
        startActivity(intent)
        stopSelf()
    }

    private fun startForegroundNotification() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.overlay_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(channel)

        val stopIntent = Intent(this, FloatingOverlayService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lityum_tile)
            .setContentTitle("Lityum AI")
            .setContentText("Yuzen pencere aktif")
            .addAction(0, "Kapat", stopPending)
            .setOngoing(true)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    companion object {
        private const val CHANNEL_ID = "lityum_overlay_channel"
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_STOP = "com.lityum.ai.overlay.STOP"
        private const val EXTRA_AUTO_VOICE = "extra_auto_voice"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context, autoStartVoice: Boolean = false) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                putExtra(EXTRA_AUTO_VOICE, autoStartVoice)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (_isRunning.value) {
                val intent = Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_STOP }
                context.startService(intent)
            }
        }
    }
}
