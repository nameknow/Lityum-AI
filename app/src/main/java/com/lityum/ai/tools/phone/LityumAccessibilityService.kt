package com.lityum.ai.tools.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

class LityumAccessibilityService : AccessibilityService() {
    private val uiDelta = UiDelta()
    private var lastPrunedNodes: Map<Int, PrunedNode> = emptyMap()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            _currentPackageName.value = pkg
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _isConnected.value = false
        instanceRef = null
        uiDelta.reset()
        super.onDestroy()
    }

    fun readScreen(forceFull: Boolean = false): Pair<PrunedScreen, String> {
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString() ?: _currentPackageName.value.orEmpty().ifBlank { "unknown" }
        val pruned = UiPruner.prune(root, pkg)
        lastPrunedNodes = pruned.nodes.associateBy { it.id }
        val formatted = uiDelta.format(pruned, forceFull)
        return pruned to formatted
    }

    fun tapNode(id: Int): Boolean {
        val meta = lastPrunedNodes[id] ?: return false
        val node = findMatchingNode(meta)
        if (node != null) {
            var target: AccessibilityNodeInfo? = node
            while (target != null) {
                if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                target = target.parent
            }
        }
        return tapCoordinates(meta.centerX, meta.centerY)
    }

    fun tapCoordinates(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun typeText(nodeId: Int?, text: String): Boolean {
        val target = if (nodeId != null) {
            lastPrunedNodes[nodeId]?.let(::findMatchingNode)
        } else {
            findFirstEditableNode(rootInActiveWindow)
        } ?: return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun findFirstEditableNode(root: AccessibilityNodeInfo? = rootInActiveWindow): AccessibilityNodeInfo? {
        if (root == null) return null
        if (root.isVisibleToUser && (root.isEditable || root.className?.toString()?.contains("EditText", true) == true)) {
            return root
        }
        for (i in 0 until root.childCount) {
            findFirstEditableNode(root.getChild(i))?.let { return it }
        }
        return null
    }

    fun findNodeByLabel(keywords: List<String>, root: AccessibilityNodeInfo? = rootInActiveWindow): AccessibilityNodeInfo? {
        if (root == null) return null
        if (root.isVisibleToUser) {
            val combined = "${root.text?.toString().orEmpty()} ${root.contentDescription?.toString().orEmpty()}".lowercase()
            if (keywords.any { combined.contains(it.lowercase()) }) {
                return root
            }
        }
        for (i in 0 until root.childCount) {
            findNodeByLabel(keywords, root.getChild(i))?.let { return it }
        }
        return null
    }

    fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        while (current != null) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            current = current.parent
        }
        if (node != null) {
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.width() > 0 && r.height() > 0) {
                return tapCoordinates(r.centerX(), r.centerY())
            }
        }
        return false
    }

    fun scroll(direction: String): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val cy = dm.heightPixels / 2f
        val spanY = dm.heightPixels * 0.28f
        val spanX = dm.widthPixels * 0.30f
        val (sx, sy, ex, ey) = when (direction.lowercase()) {
            "up" -> listOf(cx, cy - spanY, cx, cy + spanY)
            "left" -> listOf(cx - spanX, cy, cx + spanX, cy)
            "right" -> listOf(cx + spanX, cy, cx - spanX, cy)
            else -> listOf(cx, cy + spanY, cx, cy - spanY)
        }
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 260L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun launchApp(packageName: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { startActivity(intent); true }.getOrDefault(false)
    }

    suspend fun captureLowResScreenshot(outputFile: File): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBuffer = screenshot.hardwareBuffer
                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                            if (hwBitmap == null) {
                                cont.resume(null)
                                return
                            }
                            val soft = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                            hwBitmap.recycle()
                            val maxDim = 512
                            val longest = maxOf(soft.width, soft.height).coerceAtLeast(1)
                            val scaled = if (longest > maxDim) {
                                val ratio = maxDim.toFloat() / longest.toFloat()
                                Bitmap.createScaledBitmap(
                                    soft,
                                    (soft.width * ratio).toInt().coerceAtLeast(1),
                                    (soft.height * ratio).toInt().coerceAtLeast(1),
                                    true
                                )
                            } else {
                                soft
                            }
                            outputFile.outputStream().use { out ->
                                scaled.compress(Bitmap.CompressFormat.JPEG, 70, out)
                            }
                            if (scaled !== soft) scaled.recycle()
                            soft.recycle()
                            cont.resume(outputFile)
                        } catch (_: Exception) {
                            cont.resume(null)
                        } finally {
                            hwBuffer.close()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        cont.resume(null)
                    }
                }
            )
        }
    }

    private fun findMatchingNode(meta: PrunedNode): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val rect = Rect()
        fun search(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isVisibleToUser) {
                node.getBoundsInScreen(rect)
                val key = "${rect.left},${rect.top},${rect.right},${rect.bottom}"
                if (key == meta.boundsKey) return node
            }
            for (i in 0 until node.childCount) {
                search(node.getChild(i))?.let { return it }
            }
            return null
        }
        return search(root)
    }

    companion object {
        private var instanceRef: WeakReference<LityumAccessibilityService>? = null
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _currentPackageName = MutableStateFlow<String?>(null)
        val currentPackageName: StateFlow<String?> = _currentPackageName.asStateFlow()

        fun instance(): LityumAccessibilityService? = instanceRef?.get()
    }
}
