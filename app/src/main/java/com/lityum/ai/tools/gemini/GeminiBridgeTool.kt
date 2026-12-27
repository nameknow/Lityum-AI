package com.lityum.ai.tools.gemini

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.lityum.ai.data.GeminiHandoffDraft
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import com.lityum.ai.tools.phone.LityumAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

class GeminiBridgeTool(
    private val context: Context
) : LityumTool {
    private val json = Json { ignoreUnknownKeys = true }

    override val name: String = "gemini_bridge"
    override val oneLineSummary: String =
        "Prepare a task prompt for the installed Gemini app (with optional target_mode and target_model) and show an approval card in chat."

    override val detailedGuide: String = """Tool: gemini_bridge
Prepares a prompt-engineered task for the installed Gemini Android app (com.google.android.apps.bard) and displays an approval card in chat. When the user approves, Lityum AI opens Gemini, selects the requested mode/model if visible, pastes the prompt, and taps Send.
Parameters (JSON):
- prompt (required, string): Clear, detailed task prompt crafted for Gemini.
- target_mode (optional, string): Desired mode/tool inside Gemini (e.g. "Görev Modu", "Task Mode", "Deep Research", "Canvas").
- target_model (optional, string): Desired Gemini model name to select in the app picker if visible."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return ToolExecutionResult("", name, "Hata: Geçersiz JSON parametreleri.", isError = true)

        val draft = GeminiHandoffDraft(
            prompt = obj["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            targetMode = obj["target_mode"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            targetModel = obj["target_model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        )
        return executeDraft(draft)
    }

    suspend fun executeDraft(draft: GeminiHandoffDraft): ToolExecutionResult = withContext(Dispatchers.Main) {
        val prompt = draft.prompt.trim()
        val targetMode = draft.targetMode.trim()
        val targetModel = draft.targetModel.trim()
        if (prompt.isEmpty()) {
            return@withContext ToolExecutionResult("", name, "Hata: Prompt boş olamaz.", isError = true)
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(GEMINI_PACKAGE)
            ?: return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Hata: Gemini uygulaması ($GEMINI_PACKAGE) cihazda yüklü değil.",
                isError = true
            )

        copyToClipboard(prompt)
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { context.startActivity(launchIntent) }
            .onFailure { err ->
                return@withContext ToolExecutionResult("", name, "Gemini uygulaması açılamadı: ${err.message}", isError = true)
            }

        val service = LityumAccessibilityService.instance()
            ?: return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Gemini uygulaması açıldı ve prompt panoya kopyalandı. Otomatik mod seçimi ve gönderim için Ayarlar'dan Erişilebilirlik iznini açın.",
                isError = false
            )

        val steps = mutableListOf("Gemini açıldı")
        val ready = waitForGeminiWindow(service)
        if (!ready) {
            return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Gemini açıldı (prompt panoda), ancak pencere zaman aşımına uğradı.",
                isError = true
            )
        }

        if (targetModel.isNotEmpty()) {
            val picked = trySelectModel(service, targetModel)
            steps.add(if (picked) "Model seçildi: $targetModel" else "Model seçici bulunamadı")
        }

        if (targetMode.isNotEmpty()) {
            val pickedMode = trySelectMode(service, targetMode)
            steps.add(if (pickedMode) "Mod seçildi: $targetMode" else "Mod bulunamadı ($targetMode)")
        }

        val inputNode = service.findFirstEditableNode()
            ?: return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "${steps.joinToString(" -> ")}. Prompt alanı bulunamadı (prompt panoda).",
                isError = true
            )

        val inserted = insertPrompt(inputNode, prompt)
        if (!inserted) {
            return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "${steps.joinToString(" -> ")}. Prompt alana yazılamadı (panoda hazır).",
                isError = true
            )
        }
        steps.add("Prompt yapıştırıldı")
        delay(350)

        val sendNode = service.findNodeByLabel(SEND_KEYWORDS)
        val sent = if (sendNode != null) service.clickNodeOrParent(sendNode) else false
        steps.add(if (sent) "Gönderildi" else "Gönder düğmesi bulunamadı; elle gönderebilirsiniz")

        ToolExecutionResult(
            invocationId = "",
            toolName = name,
            output = steps.joinToString(" -> "),
            isError = !sent
        )
    }

    private suspend fun waitForGeminiWindow(service: LityumAccessibilityService): Boolean {
        repeat(12) {
            delay(350)
            val pkg = service.rootInActiveWindow?.packageName?.toString()
            if (pkg == GEMINI_PACKAGE) return true
        }
        return false
    }

    private suspend fun trySelectModel(service: LityumAccessibilityService, targetModel: String): Boolean {
        val picker = service.findNodeByLabel(MODEL_PICKER_KEYWORDS) ?: return false
        if (!service.clickNodeOrParent(picker)) return false
        delay(500)
        val option = service.findNodeByLabel(listOf(targetModel)) ?: return false
        val selected = service.clickNodeOrParent(option)
        if (selected) delay(350)
        return selected
    }

    private suspend fun trySelectMode(service: LityumAccessibilityService, targetMode: String): Boolean {
        val keywords = buildModeKeywords(targetMode)
        val direct = service.findNodeByLabel(keywords)
        if (direct != null && service.clickNodeOrParent(direct)) {
            delay(400)
            return true
        }
        val menuTrigger = service.findNodeByLabel(TOOLS_MENU_KEYWORDS) ?: return false
        if (!service.clickNodeOrParent(menuTrigger)) return false
        delay(500)
        val option = service.findNodeByLabel(keywords) ?: return false
        val selected = service.clickNodeOrParent(option)
        if (selected) delay(400)
        return selected
    }

    private fun buildModeKeywords(targetMode: String): List<String> {
        val lower = targetMode.lowercase(Locale.US)
        return buildList {
            add(targetMode)
            if (lower.contains("görev") || lower.contains("gorev") || lower.contains("task")) {
                addAll(listOf("görev modu", "gorev modu", "görev", "task mode", "tasks", "agent"))
            }
            if (lower.contains("araştırma") || lower.contains("research")) {
                addAll(listOf("deep research", "derin araştırma"))
            }
            if (lower.contains("canvas") || lower.contains("tuval")) {
                addAll(listOf("canvas", "tuval"))
            }
        }.distinct()
    }

    private fun insertPrompt(node: AccessibilityNodeInfo, prompt: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prompt)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return true
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Lityum Gemini Prompt", text))
    }

    private companion object {
        const val GEMINI_PACKAGE = "com.google.android.apps.bard"
        val SEND_KEYWORDS = listOf("send", "gönder", "gonder", "submit")
        val MODEL_PICKER_KEYWORDS = listOf("gemini", "pro", "flash", "thinking", "model")
        val TOOLS_MENU_KEYWORDS = listOf("araçlar", "araclar", "tools", "mod", "mode", "ekle", "add", "plus")
    }
}
