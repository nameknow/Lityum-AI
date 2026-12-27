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
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lityum.ai.AppContainer
import com.lityum.ai.MainActivity
import com.lityum.ai.R
import com.lityum.ai.components.LityumTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

class FloatingOverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var lifecycleOwner: OverlayLifecycleOwner
    private lateinit var controller: OverlayController
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var expandedX = 0
    private var expandedY = 0
    private var minimizedX = 0
    private var minimizedY = 0
    private var isCurrentlyMinimized = false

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

        val dm = resources.displayMetrics
        val expandedWidth = compactOverlayWidthPx()
        expandedX = ((dm.widthPixels - expandedWidth) / 2).coerceAtLeast(0)
        expandedY = (dm.heightPixels * 0.62f).roundToInt()
        minimizedX = (dm.widthPixels - (68 * dm.density).roundToInt()).coerceAtLeast(0)
        minimizedY = (dm.heightPixels * 0.65f).roundToInt()

        val params = WindowManager.LayoutParams(
            expandedWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = expandedX
            y = expandedY
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        layoutParams = params

        val view = ComposeView(this).apply {
            lifecycleOwner.attachTo(this)
            setContent {
                LityumTheme {
                    OverlayUi(
                        controller = controller,
                        onDragDelta = { dx, dy -> handleDrag(dx, dy) },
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

    private fun compactOverlayWidthPx(): Int {
        val dm = resources.displayMetrics
        return minOf((dm.widthPixels * 0.88f).roundToInt(), (336 * dm.density).roundToInt())
    }

    private fun handleDrag(dx: Float, dy: Float) {
        val params = layoutParams ?: return
        val view = composeView ?: return
        val dm = resources.displayMetrics
        val viewW = view.width.takeIf { it > 0 } ?: if (isCurrentlyMinimized) (64 * dm.density).roundToInt() else compactOverlayWidthPx()
        val viewH = view.height.takeIf { it > 0 } ?: (120 * dm.density).roundToInt()
        val topMargin = (28 * dm.density).roundToInt()
        val bottomMargin = (24 * dm.density).roundToInt()

        val newX = (params.x + dx.roundToInt()).coerceIn(0, (dm.widthPixels - viewW).coerceAtLeast(0))
        val newY = (params.y + dy.roundToInt()).coerceIn(topMargin, (dm.heightPixels - viewH - bottomMargin).coerceAtLeast(topMargin))
        params.x = newX
        params.y = newY
        if (isCurrentlyMinimized) {
            minimizedX = newX
            minimizedY = newY
        } else {
            expandedX = newX
            expandedY = newY
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun applyWindowMode(minimized: Boolean) {
        val params = layoutParams ?: return
        val view = composeView ?: return
        isCurrentlyMinimized = minimized
        params.gravity = Gravity.TOP or Gravity.START
        if (minimized) {
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.x = minimizedX
            params.y = minimizedY
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            params.width = compactOverlayWidthPx()
            params.x = expandedX
            params.y = expandedY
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
            .setContentText("Yüzen pencere aktif")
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
