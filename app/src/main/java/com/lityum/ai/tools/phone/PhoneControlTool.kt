package com.lityum.ai.tools.phone

import android.content.Context
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

class PhoneControlTool(
    private val context: Context
) : LityumTool {
    private val json = Json { ignoreUnknownKeys = true }

    override val name: String = "phone_control"
    override val oneLineSummary: String =
        "Read pruned Android screen state and perform taps/typing/scrolls via Accessibility."

    override val detailedGuide: String = """Tool: phone_control
Controls the Android screen using token-pruned Accessibility nodes and automatic low-res vision fallback when <3 interactive nodes exist.
Parameters (JSON):
- action (required): read_screen | tap | tap_xy | type | scroll | back | home | launch_app | screenshot
- node_id (int): Node ID from read_screen (for tap/type)
- x, y (int): Coordinates (for tap_xy)
- text (string): Text to input (for type)
- direction (string): down | up | left | right (for scroll)
- package_name (string): Android package name (for launch_app)
- force_full (bool): Return full node list instead of delta (for read_screen)"""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult = withContext(Dispatchers.Main) {
        val service = LityumAccessibilityService.instance()
            ?: return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Hata: Lityum Erişilebilirlik Servisi aktif değil. Ayarlar sekmesinden Erişilebilirlik iznini açın.",
                isError = true
            )

        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return@withContext ToolExecutionResult("", name, "Hata: Geçersiz JSON parametreleri.", isError = true)

        val action = obj["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val activePackage = LityumAccessibilityService.currentPackageName.value
        val guardDecision = PhoneActionGuard.check(action, activePackage)
        if (!guardDecision.allowed) {
            return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = guardDecision.reason ?: "Güvenlik nedeniyle engellendi.",
                isError = true
            )
        }

        when (action) {
            "read_screen" -> {
                val forceFull = obj["force_full"]?.jsonPrimitive?.booleanOrNull == true
                val (pruned, formatted) = service.readScreen(forceFull)
                val visionFile = if (pruned.interactiveCount < 3) captureFallbackScreenshot(service) else null
                val note = if (visionFile != null) {
                    "\n[Düşük etkileşimli düğüm (${pruned.interactiveCount} < 3): görsel analiz için düşük çözünürlüklü ekran görüntüsü eklendi.]"
                } else ""
                ToolExecutionResult("", name, formatted + note, visionImagePath = visionFile?.absolutePath, isError = false)
            }
            "tap" -> {
                val nodeId = obj["node_id"]?.jsonPrimitive?.intOrNull
                    ?: return@withContext ToolExecutionResult("", name, "Hata: tap için node_id gerekli.", isError = true)
                val ok = service.tapNode(nodeId)
                delay(250)
                val (_, formatted) = service.readScreen(forceFull = false)
                ToolExecutionResult("", name, "tap([$nodeId]): ${if (ok) "OK" else "Başarısız"}\n$formatted", isError = !ok)
            }
            "tap_xy" -> {
                val x = obj["x"]?.jsonPrimitive?.intOrNull
                val y = obj["y"]?.jsonPrimitive?.intOrNull
                if (x == null || y == null) {
                    return@withContext ToolExecutionResult("", name, "Hata: tap_xy için x ve y gerekli.", isError = true)
                }
                val ok = service.tapCoordinates(x, y)
                delay(250)
                val (_, formatted) = service.readScreen(forceFull = false)
                ToolExecutionResult("", name, "tap_xy($x,$y): ${if (ok) "OK" else "Başarısız"}\n$formatted", isError = !ok)
            }
            "type" -> {
                val nodeId = obj["node_id"]?.jsonPrimitive?.intOrNull
                val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val ok = service.typeText(nodeId, text)
                delay(200)
                ToolExecutionResult("", name, "type: ${if (ok) "OK" else "Yazılabilir alan bulunamadı"}", isError = !ok)
            }
            "scroll" -> {
                val dir = obj["direction"]?.jsonPrimitive?.contentOrNull ?: "down"
                val ok = service.scroll(dir)
                delay(300)
                val (_, formatted) = service.readScreen(forceFull = false)
                ToolExecutionResult("", name, "scroll($dir): ${if (ok) "OK" else "Başarısız"}\n$formatted", isError = !ok)
            }
            "back" -> {
                val ok = service.pressBack()
                delay(250)
                val (_, formatted) = service.readScreen(forceFull = false)
                ToolExecutionResult("", name, "back: ${if (ok) "OK" else "Başarısız"}\n$formatted", isError = !ok)
            }
            "home" -> {
                val ok = service.pressHome()
                ToolExecutionResult("", name, "home: ${if (ok) "OK" else "Başarısız"}", isError = !ok)
            }
            "launch_app" -> {
                val pkg = obj["package_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (pkg.isEmpty()) {
                    return@withContext ToolExecutionResult("", name, "Hata: package_name gerekli.", isError = true)
                }
                val ok = service.launchApp(pkg)
                if (ok) delay(600)
                ToolExecutionResult("", name, "launch_app($pkg): ${if (ok) "OK" else "Uygulama bulunamadı"}", isError = !ok)
            }
            "screenshot" -> {
                val file = captureFallbackScreenshot(service)
                if (file != null) {
                    ToolExecutionResult("", name, "Ekran görüntüsü yakalandı ve modele eklendi.", visionImagePath = file.absolutePath, isError = false)
                } else {
                    ToolExecutionResult("", name, "Hata: Ekran görüntüsü yakalanamadı (API 30+ ve izin gerekir).", isError = true)
                }
            }
            else -> ToolExecutionResult("", name, "Hata: Bilinmeyen action '$action'.", isError = true)
        }
    }

    private suspend fun captureFallbackScreenshot(service: LityumAccessibilityService): File? {
        val dir = File(context.cacheDir, "vision").apply { mkdirs() }
        val file = File(dir, "screen_fallback.jpg")
        return service.captureLowResScreenshot(file)
    }
}
