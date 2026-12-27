package com.lityum.ai.data

/**
 * Verified December 2026 per-1M-token pricing catalog.
 * Strictly includes Gemini, Anthropic, DeepSeek, OpenAI, and Groq.
 * OpenRouter and Hugging Face are intentionally excluded from this info table.
 */
object ModelCatalog {
    val entries: List<ModelCatalogItem> = listOf(
        // Gemini (Google Cloud / Gemini API, Dec 2026)
        ModelCatalogItem(ProviderId.GEMINI, "Gemini 4 Carbon", "gemini-4-carbon", "$4.00", "$20.00", "$0.20", "En Guclu"),
        ModelCatalogItem(ProviderId.GEMINI, "Gemini 4 Neon", "gemini-4-neon", "$3.00", "$15.00", "$0.15", "Amiral Dengeli"),
        ModelCatalogItem(ProviderId.GEMINI, "Gemini Helium", "gemini-helium", "$1.50", "$7.50", "$0.075", "Hizli"),
        ModelCatalogItem(ProviderId.GEMINI, "Gemini 3.5 Flash-Lite", "gemini-3.5-flash-lite", "$0.30", "$2.50", "$0.03", "En Iyi F/P"),

        // Anthropic (Claude Platform Docs, Dec 2026)
        ModelCatalogItem(ProviderId.ANTHROPIC, "Claude Fable 5.2", "claude-fable-5-2", "$8.00", "$40.00", "$0.20", "En Guclu Ajan"),
        ModelCatalogItem(ProviderId.ANTHROPIC, "Claude Opus 5.6", "claude-opus-5-6", "$4.00", "$20.00", "$0.20", "Kod & Mantik"),
        ModelCatalogItem(ProviderId.ANTHROPIC, "Claude Sonnet 5.6", "claude-sonnet-5-6", "$2.00", "$10.00", "$0.10", "En Iyi Denge"),
        ModelCatalogItem(ProviderId.ANTHROPIC, "Claude Haiku 5.5", "claude-haiku-5-5", "$0.10", "$0.50", "$0.01", "Ultra F/P"),

        // OpenAI (OpenAI API Docs, Dec 2026)
        ModelCatalogItem(ProviderId.OPENAI, "GPT-6.3 Astra", "gpt-6.3-astra", "$8.00", "$40.00", "$0.40", "En Guclu"),
        ModelCatalogItem(ProviderId.OPENAI, "GPT-6.2 Sol", "gpt-6.2-sol", "$2.00", "$10.00", "$0.10", "Dengeli"),
        ModelCatalogItem(ProviderId.OPENAI, "GPT-6.1 Terra", "gpt-6.1-terra", "$1.00", "$5.00", "$0.05", "Akilli F/P"),
        ModelCatalogItem(ProviderId.OPENAI, "GPT-6 Luna", "gpt-6-luna", "$0.10", "$0.50", "$0.01", "Ultra F/P"),

        // DeepSeek (DeepSeek API Docs, Dec 2026 — Peak rates shown; Off-peak 50% off)
        ModelCatalogItem(ProviderId.DEEPSEEK, "DeepSeek-V4-Pro", "deepseek-v4-pro", "$1.32", "$3.96", "$0.044", "Guclu F/P"),
        ModelCatalogItem(ProviderId.DEEPSEEK, "DeepSeek-V4.1-Flash", "deepseek-flash", "$0.30", "$1.20", "$0.006", "En Ucuz + Vision"),

        // Groq (Groq Console Docs, Dec 2026)
        ModelCatalogItem(ProviderId.GROQ, "Qwen 3.8 27B", "qwen/qwen3.8-27b", "$0.80", "$4.00", "$0.40", "450 t/s"),
        ModelCatalogItem(ProviderId.GROQ, "GPT-OSS 120B", "openai/gpt-oss-120b", "$0.33", "$0.71", "$0.17", "500 t/s F/P"),
        ModelCatalogItem(ProviderId.GROQ, "GPT-OSS 20B", "openai/gpt-oss-20b", "$0.17", "$0.36", "$0.085", "1000 t/s")
    ).filter { it.provider.showInModelCatalog }
}
