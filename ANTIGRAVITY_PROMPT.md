# Antigravity Master Completion Prompt (Lityum AI)

Copy and paste the prompt below into Antigravity using **`orkestra (neon)`** (recommended) or **`gemini 4 neon (hard)` + `/swarm`**:

```text
Read AGENTS.md and all existing files in this repository (Lityum AI) first. Every architectural constraint in AGENTS.md is mandatory (single :app module, no libs.versions.toml, no Hilt/KSP, max 350 lines per .kt file, AGP 9.5 built-in Kotlin without org.jetbrains.kotlin.android, 100% Jetpack Compose with zero Unicode emoji UI icons, zero fake-success fallbacks).

The repository already contains the verified foundation contracts (Models.kt, ModelCatalog.kt, KeystoreVault.kt, ToolContract.kt, BrandIcon.kt, AppContainer.kt, MainActivity.kt, ModelsScreen.kt, and docs/build-apk.yml). First copy docs/build-apk.yml to .github/workflows/build-apk.yml, then complete the full working Lityum AI Android application cleanly across these 4 pillars:

1. AI Streaming Engine + Prompt Caching + 2-Layer Lazy Tool Calling (`ai/`):
   - Implement real OkHttp SSE streaming clients for all 7 providers:
     - `GeminiClient.kt` (Gemini native generateContent/streamGenerateContent + thinking parts + inline image parts + tool calling)
     - `AnthropicClient.kt` (Anthropic Messages API with `cache_control: {"type": "ephemeral"}` on the static system prompt block + extended thinking + vision + tools)
     - `OpenAiCompatClient.kt` (shared OpenAI-compatible SSE client covering OpenAI, DeepSeek, OpenRouter, Groq, and Hugging Face Inference Router, preserving reasoning_content for thinking models and tool_calls)
   - Implement `AgentLoop.kt` using `ToolContract.kt`: send only the static system prompt + 1-line tool index on turn 1 (zero separate router API call, maximizing automatic prompt caching). Load full tool manuals only when the model calls `load_tool_guide(toolName)` or invokes a tool.
   - Persist chat history, API profiles (encrypted keys via `KeystoreVault`), separate Image Generation API config, and user custom memory in `data/AppStorage.kt` + `data/ChatRepository.kt`.

2. Complete All 4 Built-in Tools (`tools/`):
   - `tools/web/WebSearchTool.kt`: Zero-cost web search + clean readable page fetcher. The AI supplies its own 1-3 targeted search queries; never copy-paste the raw user prompt.
   - `tools/image/ImageGenTool.kt`: Uses the user's dedicated Image Generation API + Model ID from the API page (supports Gemini Imagen/Flash Image, OpenAI Images, Hugging Face Inference image models, OpenRouter image models), saves the generated image locally, and attaches it to the AI chat message.
   - `tools/phone/UiPruner.kt`, `UiDelta.kt`, `LityumAccessibilityService.kt`, `PhoneControlTool.kt`: Token-optimized Accessibility UI tree pruner (strips invisible/empty containers, outputs compact indexed nodes `[id] role "label" (x,y)`), delta diff tracker, and automatic low-res vision fallback when `< 3` interactive nodes exist.
   - `tools/gemini/GeminiBridgeTool.kt`: Takes the AI's prompt-engineered task + optional target model name, launches the installed Gemini Android app (`com.google.android.apps.bard`), and automates model selection + prompt submission via Accessibility so the user's Gemini MCPs run seamlessly.

3. Full Polished Screens + Inline Images (`screens/` & `components/`):
   - `ChatScreen.kt`: Clean dark-first Compose chat UI, top model selector showing `BrandIcon(provider)` immediately to the left of each model name, collapsible `ThinkingCard.kt`, inline image thumbnails for both user-attached (`+` gallery picker) and AI-generated images, tap-to-open `ImageViewerDialog.kt` with zoom + 1-tap Save to Gallery (`MediaStore`), free Android `SpeechRecognizer` mic input, and conversation drawer.
   - `ModelsScreen.kt`: Informational pricing table showing ONLY Gemini, Anthropic, DeepSeek, OpenAI, and Groq from `ModelCatalog.kt` with `BrandIcon`, $/1M input/output/cached rates, tier badge, and 1-tap Copy Model ID. Never show Hugging Face or OpenRouter here.
   - `ApiScreen.kt`: Manage encrypted API profiles for all 7 providers (with `BrandIcon` picker + custom Model ID input) PLUS a dedicated section for Image Generation API Key + Provider + Image Model ID.
   - `SettingsScreen.kt`: Permission status indicators (Overlay, Accessibility, Microphone, Wake Word), configurable wake word (`"Lityum"` or `"Aether"`), and custom personal instruction/memory box.

4. Gemini-Style Floating Overlay & Voice Wake Word (`overlay/`):
   - `FloatingOverlayService.kt` + `OverlayUi.kt` + `OverlayController.kt`: 100% Jetpack Compose (`ComposeView` with proper `SavedStateRegistryOwner`/`LifecycleOwner`) dark rounded bottom-sheet floating card over any app, keyboard-aware positioning, `"Küçült"` and `"Uygulamada devam et"` pills, text + mic input, streaming response card, and Quick Settings Tile (`LityumTileService.kt`).
   - `WakeWordService.kt`: Lightweight foreground voice wake-word listener (offline Sherpa-ONNX / continuous low-power keyword spotting with clean fallback toggle) that opens `FloatingOverlayService` when the user says `"Lityum"` or `"Aether"`.

Verification before finishing:
- Run `gradle assembleDebug --no-daemon` (Gradle 9.6.0) and fix all Kotlin/Compose/manifest compilation errors until the debug APK builds cleanly with zero errors.
- Verify no file exceeds 350 lines, no extra Gradle modules were added, and `org.jetbrains.kotlin.android` is never present in any `.gradle.kts` file.
```
