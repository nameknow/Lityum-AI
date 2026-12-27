# AGENTS.md — Lityum AI Architectural Rules

Follow every rule in this file strictly when modifying or completing this repository.

## 1. Hard Structural Rules (Discord-Bot Flat Layout)

- **Single `:app` Gradle module ONLY.** Never add `:core:*`, `:feature:*`, or `:domain` Gradle modules.
- **No `gradle/libs.versions.toml`, no Hilt/Dagger, no KSP.** Keep direct dependency coordinates in `app/build.gradle.kts` and manual DI in `AppContainer.kt`.
- **Hard File-Size Ceiling: 350 lines (~14 KB) per `.kt` file.** If a file approaches 350 lines, split it into focused sibling files inside its folder immediately.
- **Package root:** `com.lityum.ai` under `app/src/main/java/com/lityum/ai/`:
  - `MainActivity.kt` — Thin entry point + navigation (<150 lines)
  - `AppContainer.kt` — Manual singleton dependency wiring
  - `data/` — `Models.kt`, `ModelCatalog.kt`, `KeystoreVault.kt`, `AppStorage.kt`, `ChatRepository.kt`
  - `ai/` — Provider HTTP/SSE clients (`GeminiClient.kt`, `AnthropicClient.kt`, `OpenAiCompatClient.kt`), `PromptCacheBuilder.kt`, `AgentLoop.kt`
  - `tools/` — `ToolContract.kt`, `web/`, `image/`, `phone/`, `gemini/`
  - `overlay/` — `FloatingOverlayService.kt`, `OverlayUi.kt`, `OverlayController.kt`, `WakeWordService.kt`
  - `screens/` — `ChatScreen.kt`, `ModelsScreen.kt`, `ApiScreen.kt`, `SettingsScreen.kt`
  - `components/` — `BrandIcon.kt`, `ModelPickerSheet.kt`, `ImageViewerDialog.kt`, `ThinkingCard.kt`

## 2. AGP 9.5 & Gradle 9.6 Rules (Do NOT Break CI)

- AGP `9.5.3` enables built-in Kotlin by default. **NEVER** add `id("org.jetbrains.kotlin.android")` or `composeOptions { kotlinCompilerExtensionVersion }`.
- Keep `compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`, JDK `17`, Compose BOM `2026.12.00`.
- Copy `docs/build-apk.yml` to `.github/workflows/build-apk.yml` (zero-wrapper mode: `gradle/actions/setup-gradle@v6` with `gradle-version: "9.6.0"` and `validate-wrappers: false`). Never add `cache: 'gradle'` to `actions/setup-java@v6`.

## 3. Product & Token-Optimization Rules

- **7 API Providers:** `GEMINI`, `ANTHROPIC`, `DEEPSEEK`, `OPENAI`, `OPENROUTER`, `GROQ`, `HUGGINGFACE`.
- **Models Info Page:** Display ONLY `GEMINI`, `ANTHROPIC`, `DEEPSEEK`, `OPENAI`, and `GROQ` with verified per-1M-token input/output pricing. **NEVER** display `HUGGINGFACE` or `OPENROUTER` in `ModelsScreen.kt`.
- **Brand Icons:** Always render `BrandIcon(provider)` immediately to the left of every model name in both `ModelsScreen` and the chat model selector.
- **API Page:** Support adding custom API profiles (`ProviderId` + encrypted API key + custom `modelId`) AND a separate **Image Generation API / Model ID** section.
- **Prompt Caching Prefix Rule:** Keep static system instructions + compact 1-line tool index at the very top of every request (100% byte-identical across turns). Place dynamic context (date/time, active app, user instructions) at the bottom. For Anthropic, attach `cache_control: { "type": "ephemeral" }` to the static system block.
- **2-Layer Lazy Tool Loading:** Never dump full tool documentation into every message. Send only the 1-line tool index; load full instructions and pruned screen state only when the model invokes a tool.
- **Smart Web Search:** Never pass the user's raw prompt verbatim to a search engine. The AI model must formulate 1-3 focused search queries via `web_search(queries)`.
- **Chat Images:** Render user-attached and AI-generated images inline in chat bubbles with tap-to-zoom fullscreen viewer + 1-tap Save to Gallery (`MediaStore`).
- **UI Quality:** 100% Jetpack Compose everywhere (including `ComposeView` in floating overlays). Zero `LinearLayout`, zero Unicode emojis as UI icons, zero silent fake-data fallbacks.
