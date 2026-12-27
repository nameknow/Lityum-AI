# AGENTS.md — Lityum AI Architectural Rules

Follow every rule in this file strictly when modifying or completing this repository.

## 1. Hard Structural Rules (Flat Single-Module Layout)

- **Single `:app` Gradle module ONLY.** Never add `:core:*`, `:feature:*`, or `:domain` Gradle modules.
- **No `gradle/libs.versions.toml`, no Hilt/Dagger, no KSP, no Room, no Ktor.** Keep direct dependency coordinates in `app/build.gradle.kts` and manual DI in `AppContainer.kt`.
- **Hard File-Size Ceiling: 350 lines (~14 KB) per `.kt` file.** If a file approaches 350 lines, split it into focused sibling files inside its folder immediately.
- **Package root:** `com.lityum.ai` under `app/src/main/java/com/lityum/ai/`:
  - `MainActivity.kt` — Thin entry point + drawer navigation (<150 lines)
  - `AppContainer.kt` — Manual singleton dependency wiring + MCP approval gate
  - `data/` — `Models.kt`, `ModelCatalog.kt`, `KeystoreVault.kt`, `AppStorage.kt`, `ChatRepository.kt`, `SkillRepository.kt`, `SlashSkillParser.kt`, `MemoryModels.kt`, `MemoryQuerySanitizer.kt`, `MemoryDatabase.kt`, `MemoryDatabaseSchema.kt`, `DocumentExtractor.kt`
  - `ai/` — Provider HTTP/SSE clients (`GeminiClient.kt`, `AnthropicClient.kt`, `OpenAiCompatClient.kt`), `SseReader.kt`, `PromptCacheBuilder.kt`, `AgentHistoryBuilder.kt`, `AgentLoop.kt`
  - `tools/` — `ToolContract.kt`, `web/` (`WebSearchTool.kt`, `WebUrlGuard.kt`), `image/`, `skills/` (`SkillManagerTool.kt`), `memory/` (`MemoryTool.kt`), `mcp/` (`McpModels.kt`, `McpRepository.kt`, `McpProtocolHelper.kt`, `McpHttpClient.kt`, `McpTool.kt`)
  - `screens/` — `ChatScreen.kt`, `ChatChrome.kt`, `ChatComposer.kt`, `ChatTurnRunner.kt`, `ChatMessageBubble.kt`, `SkillsScreen.kt`, `McpScreen.kt`, `McpServerDialog.kt`, `ModelsScreen.kt`, `ApiScreen.kt`, `SettingsScreen.kt`, `AppDrawer.kt`
  - `components/` — `LityumTheme.kt`, `BrandIcon.kt`, `ModelPickerSheet.kt`, `ComposerMenuSheet.kt`, `ImageViewerDialog.kt`, `ThinkingCard.kt`, `UsageStatsCard.kt`, `WebSourcesBar.kt`, `McpApprovalCard.kt`

## 2. AGP 9.5 & Gradle 9.6 Rules (Do NOT Break CI)

- AGP `9.5.3` enables built-in Kotlin by default. **NEVER** add `id("org.jetbrains.kotlin.android")` or `composeOptions { kotlinCompilerExtensionVersion }`.
- Keep `compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`, JDK `17`, Compose BOM `2026.12.00`.
- CI runs `gradle testDebugUnitTest assembleDebug --no-daemon` in zero-wrapper mode (`gradle/actions/setup-gradle@v6`, `gradle-version: "9.6.0"`, `validate-wrappers: false`).

## 3. Product, Security & Token-Optimization Rules

- **7 API Providers:** `GEMINI`, `ANTHROPIC`, `DEEPSEEK`, `OPENAI`, `OPENROUTER`, `GROQ`, `HUGGINGFACE`.
- **Models Info Page:** Display ONLY `GEMINI`, `ANTHROPIC`, `DEEPSEEK`, `OPENAI`, and `GROQ` with verified per-1M-token input/output pricing. **NEVER** display `HUGGINGFACE` or `OPENROUTER` in `ModelsScreen.kt`.
- **Brand Icons:** Always render `BrandIcon(provider)` immediately to the left of every model name.
- **Prompt Caching Prefix Rule:** Keep static system instructions + compact 1-line tool index at the very top of every request (100% byte-identical across turns). Place dynamic context (date/time, L0 memory index, active slash skill, auto skills index, MCP server index) at the bottom.
- **2-Layer Lazy Tool, Skill, Memory & MCP Loading:** Never dump full tool, skill, L2 memory, or MCP schemas into every message. Send only the 1-line index; load full instructions/details on demand.
- **Security Guards:** Every URL fetched by `WebSearchTool` (including redirect hops) and `McpHttpClient` (unless user explicitly opts into `allowLocalNetwork` per server) MUST pass `WebUrlGuard`. MCP Bearer tokens live exclusively in `KeystoreVault`.
- **UI Quality:** 100% Jetpack Compose everywhere, Claude warm dark theme, zero Unicode emojis as UI icons, zero silent fake-data fallbacks.
