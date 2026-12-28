package com.lityum.ai.tools.modules

import android.content.Context
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptSandbox
import com.lityum.ai.data.InstalledModule
import com.lityum.ai.data.ModuleRepository
import com.lityum.ai.data.ModuleRunResult
import com.lityum.ai.data.ModuleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class ModuleSandboxRunner(
    private val context: Context,
    private val repository: ModuleRepository
) {
    private val sandboxLock = Any()
    private var sandbox: JavaScriptSandbox? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun isSupported(): Boolean = runCatching { JavaScriptSandbox.isSupported() }.getOrDefault(false)

    suspend fun execute(
        module: InstalledModule,
        paramsJson: String
    ): ModuleRunResult = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (!isSupported()) {
            return@withContext ModuleRunResult(
                ok = false,
                output = "Bu cihazda Android İzole JS/WASM Sandbox desteklenmiyor. Android System WebView'i güncelleyin.",
                durationMs = System.currentTimeMillis() - startedAt
            )
        }

        val cleanParams = paramsJson.trim().ifBlank { "{}" }
        if (runCatching { json.parseToJsonElement(cleanParams) }.isFailure) {
            return@withContext ModuleRunResult(
                ok = false,
                output = "Geçersiz JSON parametreleri.",
                durationMs = System.currentTimeMillis() - startedAt
            )
        }

        val script = repository.readEntryScript(module)
            ?: return@withContext ModuleRunResult(
                ok = false,
                output = "Modül giriş dosyası (${module.manifest.entry}) bulunamadı.",
                durationMs = System.currentTimeMillis() - startedAt
            )
        val wasmBytes = repository.readWasmBytes(module)

        val activeSandbox = runCatching { getOrCreateSandbox() }.getOrElse { err ->
            return@withContext ModuleRunResult(
                ok = false,
                output = "Sandbox başlatılamadı: ${err.message}",
                durationMs = System.currentTimeMillis() - startedAt
            )
        }

        val isolate = try {
            if (activeSandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
                val startup = IsolateStartupParameters().apply {
                    maxHeapSizeBytes = MAX_HEAP_BYTES
                }
                activeSandbox.createIsolate(startup)
            } else {
                activeSandbox.createIsolate()
            }
        } catch (e: Exception) {
            resetSandbox()
            return@withContext ModuleRunResult(
                ok = false,
                output = "İzole motor ortamı oluşturulamadı: ${e.message}",
                durationMs = System.currentTimeMillis() - startedAt
            )
        }

        try {
            val supportsNamedData = activeSandbox.isFeatureSupported(
                JavaScriptSandbox.JS_FEATURE_PROVIDE_CONSUME_ARRAY_BUFFER
            )
            val supportsPromise = activeSandbox.isFeatureSupported(
                JavaScriptSandbox.JS_FEATURE_PROMISE_RETURN
            )

            if (supportsNamedData) {
                isolate.provideNamedData(NAMED_PARAMS, cleanParams.toByteArray(Charsets.UTF_8))
                if (wasmBytes != null) {
                    isolate.provideNamedData(NAMED_WASM, wasmBytes)
                }
            } else if (wasmBytes != null) {
                return@withContext ModuleRunResult(
                    ok = false,
                    output = "Cihazdaki WebView sürümü WASM veri aktarımını desteklemiyor. WebView'i güncelleyin.",
                    durationMs = System.currentTimeMillis() - startedAt
                )
            }

            val harness = buildHarness(
                userScript = script,
                fallbackParamsJson = if (supportsNamedData) null else cleanParams,
                hasWasm = wasmBytes != null,
                supportsPromise = supportsPromise
            )

            val timeoutMs = module.manifest.timeoutMs.coerceIn(
                ModuleValidator.MIN_TIMEOUT_MS,
                ModuleValidator.MAX_TIMEOUT_MS
            )
            val future = isolate.evaluateJavaScriptAsync(harness)
            val rawOutput = try {
                future.get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                future.cancel(true)
                return@withContext ModuleRunResult(
                    ok = false,
                    output = "Modül zaman aşımına uğradı (${timeoutMs} ms). Sonsuz döngü veya ağır işlem olabilir.",
                    durationMs = System.currentTimeMillis() - startedAt
                )
            }

            val elapsed = System.currentTimeMillis() - startedAt
            val (clipped, truncated) = ModuleValidator.truncateOutput(rawOutput)
            val savedPath = if (truncated) {
                repository.saveLargeOutput(module.manifest.id, rawOutput).absolutePath
            } else {
                null
            }
            val finalOutput = if (truncated) {
                "$clipped\n...[Çıktı 4000 karakterde kırpıldı; tam çıktı kaydedildi: $savedPath]"
            } else {
                clipped
            }
            ModuleRunResult(
                ok = true,
                output = finalOutput.ifBlank { "{}" },
                savedOutputPath = savedPath,
                durationMs = elapsed,
                truncated = truncated
            )
        } catch (e: Exception) {
            ModuleRunResult(
                ok = false,
                output = "Modül çalıştırma hatası: ${e.cause?.message ?: e.message}",
                durationMs = System.currentTimeMillis() - startedAt
            )
        } finally {
            runCatching { isolate.close() }
        }
    }

    private fun getOrCreateSandbox(): JavaScriptSandbox {
        synchronized(sandboxLock) {
            val current = sandbox
            if (current != null) return current
            val created = JavaScriptSandbox.createConnectedInstanceAsync(context)
                .get(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            sandbox = created
            return created
        }
    }

    private fun resetSandbox() {
        synchronized(sandboxLock) {
            runCatching { sandbox?.close() }
            sandbox = null
        }
    }

    private fun buildHarness(
        userScript: String,
        fallbackParamsJson: String?,
        hasWasm: Boolean,
        supportsPromise: Boolean
    ): String {
        val paramsLoader = if (fallbackParamsJson == null) {
            """
            async function __readParams() {
                const buf = await android.consumeNamedDataAsArrayBuffer("$NAMED_PARAMS");
                const bytes = new Uint8Array(buf);
                let out = "";
                for (let i = 0; i < bytes.length; i++) out += String.fromCharCode(bytes[i]);
                return JSON.parse(decodeURIComponent(escape(out)));
            }
            """.trimIndent()
        } else {
            val escaped = fallbackParamsJson
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
            """
            function __readParams() { return JSON.parse("$escaped"); }
            """.trimIndent()
        }

        val wasmBridge = if (hasWasm) {
            """
            const lityum = {
                loadWasm: () => android.consumeNamedDataAsArrayBuffer("$NAMED_WASM")
            };
            """.trimIndent()
        } else {
            "const lityum = { loadWasm: () => Promise.reject(new Error('No wasmFile configured')) };"
        }

        return if (supportsPromise) {
            """
            $wasmBridge
            $paramsLoader
            $userScript
            (async () => {
                if (typeof run !== 'function') throw new Error('Modülde run(params) fonksiyonu tanımlı değil.');
                const params = await __readParams();
                const res = await run(params);
                return typeof res === 'string' ? res : JSON.stringify(res ?? {});
            })();
            """.trimIndent()
        } else {
            """
            $wasmBridge
            $paramsLoader
            $userScript
            (() => {
                if (typeof run !== 'function') throw new Error('Modülde run(params) fonksiyonu tanımlı değil.');
                const res = run(__readParams());
                return typeof res === 'string' ? res : JSON.stringify(res ?? {});
            })();
            """.trimIndent()
        }
    }

    suspend fun evaluateVerificationScript(
        script: String,
        inputJson: String = "{}",
        timeoutMs: Long = 5_000L
    ): ModuleRunResult = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (!isSupported()) {
            return@withContext ModuleRunResult(
                ok = false,
                output = "Android İzole JS Sandbox desteklenmiyor; statik doğrulama kullanıldı.",
                durationMs = System.currentTimeMillis() - startedAt
            )
        }
        val cleanInput = inputJson.trim().ifBlank { "{}" }
        val activeSandbox = runCatching { getOrCreateSandbox() }.getOrElse { err ->
            return@withContext ModuleRunResult(false, "Sandbox başlatılamadı: ${err.message}", durationMs = System.currentTimeMillis() - startedAt)
        }
        val isolate = runCatching {
            if (activeSandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
                activeSandbox.createIsolate(IsolateStartupParameters().apply { maxHeapSizeBytes = MAX_HEAP_BYTES })
            } else {
                activeSandbox.createIsolate()
            }
        }.getOrElse { err ->
            resetSandbox()
            return@withContext ModuleRunResult(false, "İzole ortam oluşturulamadı: ${err.message}", durationMs = System.currentTimeMillis() - startedAt)
        }
        try {
            val wrapped = """
                const __input = $cleanInput;
                (() => {
                    const __result = (() => { $script })();
                    return typeof __result === 'string' ? __result : JSON.stringify(__result ?? { ok: true });
                })();
            """.trimIndent()
            val future = isolate.evaluateJavaScriptAsync(wrapped)
            val raw = try {
                future.get(timeoutMs.coerceIn(500L, 10_000L), TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                future.cancel(true)
                return@withContext ModuleRunResult(false, "Doğrulama betiği zaman aşımına uğradı (${timeoutMs}ms).", durationMs = System.currentTimeMillis() - startedAt)
            }
            val (clipped, truncated) = ModuleValidator.truncateOutput(raw)
            ModuleRunResult(true, clipped.ifBlank { "ok" }, durationMs = System.currentTimeMillis() - startedAt, truncated = truncated)
        } catch (e: Exception) {
            ModuleRunResult(false, "JS doğrulama hatası: ${e.cause?.message ?: e.message}", durationMs = System.currentTimeMillis() - startedAt)
        } finally {
            runCatching { isolate.close() }
        }
    }

    private companion object {
        const val MAX_HEAP_BYTES = 64L * 1024L * 1024L
        const val CONNECT_TIMEOUT_MS = 8_000L
        const val NAMED_PARAMS = "lityum_params"
        const val NAMED_WASM = "lityum_wasm"
    }
}
