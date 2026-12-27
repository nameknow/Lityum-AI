# Lityum AI

Zero-cost BYOK Android AI assistant built with a clean single-module Kotlin + Jetpack Compose architecture.

## Core Features

- **7 API Providers:** Gemini, Anthropic, DeepSeek, OpenAI, OpenRouter, Groq, Hugging Face (encrypted via Android Keystore AES-256-GCM).
- **Models Info Catalog:** Verified December 2026 per-1M-token input/output pricing table for Gemini, Anthropic, DeepSeek, OpenAI, and Groq (Hugging Face and OpenRouter intentionally hidden from the info table).
- **Brand Icons:** Vector brand badges shown immediately to the left of every model name.
- **Prompt Caching + 2-Layer Lazy Tool Loading:** Static system prompt prefix stays identical for automatic 75-90% cache discounts; tool manuals load only when invoked.
- **Built-in Tools:** AI-driven `web_search`, `generate_image` (using a dedicated Image API/Model ID), `phone_control` (token-pruned XML + delta + vision fallback), and `gemini_bridge` (prompt-engineered handoff to the Gemini app + MCPs).
- **Voice Wake Word & Floating Overlay:** Offline `"Lityum"` / `"Aether"` wake word launching a Gemini-style bottom Compose floating overlay.
- **Zero-Wrapper GitHub Actions CI:** Automatic cloud APK builds + 1-tap GitHub Release `.apk` downloads (workflow template in `docs/build-apk.yml`, copy to `.github/workflows/build-apk.yml`).

## Completing with Antigravity

Open this repository in Antigravity, ensure `AGENTS.md` is respected, and run the prompt inside `ANTIGRAVITY_PROMPT.md` using **`orkestra (neon)`** (recommended) or **`gemini 4 neon (hard)` + `/swarm`**.
