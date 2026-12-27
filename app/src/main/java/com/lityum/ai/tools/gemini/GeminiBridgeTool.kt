package com.lityum.ai.tools.gemini

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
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

class GeminiBridgeTool(
    private val context: Context
) : LityumTool {
    private val json = Json { ignoreUnknownKeys = true }

    override val name: String = "gemini_bridge"
    override val oneLineSummary: String =
        "Prompt-engineer a task and hand it off to the installed Gemini app to run user MCPs."

    override val detailedGuide: String = """Tool: gemini_bridge
Launches the installed Gemini Android app (com.google.android.apps.bard) and submits your prompt-engineered task via Accessibility so the user's connected Gemini MCPs execute seamlessly.
Parameters (JSON):
- prompt (required, string): Clear, detailed task prompt crafted for Gemini.
- target_model (optional, string): Desired Gemini model name to select in the app picker if visible."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult = withContext(Dispatchers.Main) {
        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return@withContext ToolExecutionResult("", name, "Hata: Gecersiz JSON parametreleri.", isError = true)

        val prompt = obj["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val targetModel = obj["target_model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (prompt.isEmpty()) {
            return@withContext ToolExecutionResult("", name, "Hata: prompt bos olamaz.", isError = true)
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(GEMINI_PACKAGE)
            ?: return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Hata: Gemini uygulamasi ($GEMINI_PACKAGE) cihazda yuklu degil.",
                isError = true
            )

        copyToClipboard(prompt)
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { context.startActivity(launchIntent) }
            .onFailure { err ->
                return@withContext ToolExecutionResult("", name, "Gemini uygulamasi acilamadi: ${err.message}", isError = true)
            }

        val service = LityumAccessibilityService.instance()
            ?: return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Gemini uygulamasi acildi ve prompt panoya kopyalandi. Otomatik gonderim icin Ayarlar sekmesinden Erisilebilirlik iznini acin.",
                isError = false
            )

        val steps = mutableListOf<String>("Gemini uygulamasi acildi")
        val ready = waitForGeminiWindow(service)
        if (!ready) {
            return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Gemini uygulamasi acildi (prompt panoda), ancak pencere zaman asimina ugradi.",
                isError = true
            )
        }

        if (targetModel.isNotEmpty()) {
            val picked = trySelectModel(service, targetModel)
            steps.add(if (picked) "Model secildi: $targetModel" else "Model secici bulunamadi (varsayilan model kullanildi)")
        }

        val inputNode = service.findFirstEditableNode()
            ?: return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "${steps.joinToString(" -> ")}. Prompt alani bulunamadi (prompt panoda).",
                isError = true
            )

        val inserted = insertPrompt(inputNode, prompt)
        if (!inserted) {
            return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "${steps.joinToString(" -> ")}. Prompt alana yazilamadi (panoya kopyalandi).",
                isError = true
            )
        }
        steps.add("Prompt alana yerlestirildi")
        delay(300)

        val sendNode = service.findNodeByLabel(SEND_KEYWORDS)
        val sent = if (sendNode != null) service.clickNodeOrParent(sendNode) else false
        steps.add(if (sent) "Gonder dugmesine basildi" else "Gonder dugmesi bulunamadi; lutfen elle gonderin")

        ToolExecutionResult(
            invocationId = "",
            toolName = name,
            output = steps.joinToString(" -> "),
            isError = !sent
        )
    }

    private suspend fun waitForGeminiWindow(service: LityumAccessibilityService): Boolean {
        repeat(10) {
            delay(400)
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
    }
}
