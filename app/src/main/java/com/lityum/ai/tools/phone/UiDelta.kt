package com.lityum.ai.tools.phone

class UiDelta {
    private var lastScreen: PrunedScreen? = null

    fun format(current: PrunedScreen, forceFull: Boolean = false): String {
        val previous = lastScreen
        lastScreen = current

        if (forceFull || previous == null || previous.packageName != current.packageName || previous.nodes.isEmpty()) {
            return current.formatFull()
        }

        val prevBySig = previous.nodes.groupBy { "${it.role}|${it.boundsKey}" }
        val currBySig = current.nodes.groupBy { "${it.role}|${it.boundsKey}" }

        val added = mutableListOf<PrunedNode>()
        val changed = mutableListOf<PrunedNode>()
        val removed = mutableListOf<PrunedNode>()

        for (node in current.nodes) {
            val key = "${node.role}|${node.boundsKey}"
            val oldMatch = prevBySig[key]?.firstOrNull()
            when {
                oldMatch == null -> added.add(node)
                oldMatch.label != node.label || oldMatch.flags != node.flags -> changed.add(node)
            }
        }
        for (oldNode in previous.nodes) {
            val key = "${oldNode.role}|${oldNode.boundsKey}"
            if (!currBySig.containsKey(key)) {
                removed.add(oldNode)
            }
        }

        val totalBase = maxOf(previous.nodes.size, current.nodes.size, 1)
        val changeCount = added.size + changed.size + removed.size
        if (changeCount == 0) {
            return "App: ${current.packageName} | (Ekran degismedi, interactive: ${current.interactiveCount})"
        }
        if (changeCount.toFloat() / totalBase.toFloat() >= 0.6f) {
            return current.formatFull()
        }

        val sb = StringBuilder()
        sb.append("App: ").append(current.packageName)
            .append(" | Delta (+").append(added.size)
            .append(" ~").append(changed.size)
            .append(" -").append(removed.size)
            .append(", interactive: ").append(current.interactiveCount).append(")\n")
        added.forEach { sb.append("+ ").append(it.formatLine()).append('\n') }
        changed.forEach { sb.append("~ ").append(it.formatLine()).append('\n') }
        removed.take(12).forEach {
            sb.append("- ").append(it.role).append(" \"").append(it.label).append("\"\n")
        }
        return sb.toString().trimEnd()
    }

    fun reset() {
        lastScreen = null
    }
}
