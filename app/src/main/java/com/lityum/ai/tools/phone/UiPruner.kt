package com.lityum.ai.tools.phone

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

data class PrunedNode(
    val id: Int,
    val role: String,
    val label: String,
    val centerX: Int,
    val centerY: Int,
    val boundsKey: String,
    val flags: String,
    val isInteractive: Boolean
) {
    fun signature(): String = "$role|$label|$boundsKey|$flags"

    fun formatLine(): String {
        val labelPart = if (label.isNotBlank()) " \"$label\"" else ""
        val flagPart = if (flags.isNotBlank()) " [$flags]" else ""
        return "[$id] $role$labelPart ($centerX,$centerY)$flagPart"
    }
}

data class PrunedScreen(
    val packageName: String,
    val nodes: List<PrunedNode>,
    val interactiveCount: Int,
    val timestampMs: Long = System.currentTimeMillis()
) {
    fun formatFull(): String {
        if (nodes.isEmpty()) return "App: $packageName | (0 visible nodes)"
        val header = "App: $packageName | Nodes: ${nodes.size} (interactive: $interactiveCount)"
        return header + "\n" + nodes.joinToString("\n") { it.formatLine() }
    }
}

object UiPruner {
    private const val MAX_DEPTH = 24
    private const val MAX_NODES = 80
    private const val MAX_LABEL_LEN = 60

    fun prune(root: AccessibilityNodeInfo?, packageName: String): PrunedScreen {
        if (root == null) return PrunedScreen(packageName, emptyList(), 0)
        val collected = mutableListOf<PrunedNode>()
        val seenKeys = mutableSetOf<String>()
        var nextId = 1
        var interactiveCount = 0

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_DEPTH || collected.size >= MAX_NODES) return
            if (!node.isVisibleToUser) return

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val hasValidBounds = rect.width() > 2 && rect.height() > 2 && rect.right > 0 && rect.bottom > 0

            val label = extractLabel(node)
            val isClickable = node.isClickable
            val isEditable = node.isEditable
            val isCheckable = node.isCheckable
            val isScrollable = node.isScrollable
            val isInteractive = isClickable || isEditable || isCheckable || isScrollable

            if (hasValidBounds && (isInteractive || label.isNotBlank())) {
                val role = mapRole(node.className?.toString().orEmpty(), isEditable, isCheckable, isScrollable, isClickable)
                val cx = rect.centerX()
                val cy = rect.centerY()
                val dedupKey = "$role|$label|$cx|$cy"
                if (seenKeys.add(dedupKey)) {
                    val flags = buildFlags(node, isClickable, isEditable, isCheckable, isScrollable)
                    collected.add(
                        PrunedNode(
                            id = nextId++,
                            role = role,
                            label = label,
                            centerX = cx,
                            centerY = cy,
                            boundsKey = "${rect.left},${rect.top},${rect.right},${rect.bottom}",
                            flags = flags,
                            isInteractive = isInteractive
                        )
                    )
                    if (isInteractive) interactiveCount++
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (collected.size >= MAX_NODES) break
                visit(node.getChild(i), depth + 1)
            }
        }

        visit(root, 0)
        return PrunedScreen(packageName, collected, interactiveCount)
    }

    private fun extractLabel(node: AccessibilityNodeInfo): String {
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val chosen = when {
            text.isNotEmpty() -> text
            desc.isNotEmpty() -> desc
            else -> ""
        }
        return chosen.replace(Regex("\\s+"), " ").take(MAX_LABEL_LEN)
    }

    private fun mapRole(
        className: String,
        isEditable: Boolean,
        isCheckable: Boolean,
        isScrollable: Boolean,
        isClickable: Boolean
    ): String {
        val lower = className.lowercase()
        return when {
            isEditable || lower.contains("edittext") -> "input"
            lower.contains("switch") -> "sw"
            lower.contains("checkbox") || isCheckable -> "chk"
            lower.contains("button") -> "btn"
            lower.contains("tab") -> "tab"
            lower.contains("imageview") || lower.contains("imagebutton") -> if (isClickable) "btn" else "img"
            lower.contains("recyclerview") || lower.contains("listview") || lower.contains("scrollview") || isScrollable -> "list"
            isClickable -> "item"
            else -> "txt"
        }
    }

    private fun buildFlags(
        node: AccessibilityNodeInfo,
        isClickable: Boolean,
        isEditable: Boolean,
        isCheckable: Boolean,
        isScrollable: Boolean
    ): String {
        val parts = mutableListOf<String>()
        if (isClickable) parts.add("click")
        if (isEditable) parts.add("edit")
        if (isCheckable) parts.add(if (node.isChecked) "on" else "off")
        if (isScrollable) parts.add("scroll")
        if (node.isSelected) parts.add("sel")
        if (!node.isEnabled) parts.add("dis")
        return parts.joinToString(",")
    }
}
