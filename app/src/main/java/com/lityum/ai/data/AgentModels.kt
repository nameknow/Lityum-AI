package com.lityum.ai.data

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class AgentPhase(val label: String) {
    IDLE("Hazır"),
    PLAN("Planlama"),
    EXECUTE("Uygulama"),
    VERIFY("Doğrulama")
}

@Serializable
enum class AgentProfile(val label: String, val description: String) {
    AUTO("Otomatik", "İsteğe göre en uygun profili seçer"),
    CODING("Kodlama", "Yerel dosya, patch ve snapshot ile geliştirme"),
    RESEARCH("Araştırma", "Paralel web, belge ve hafıza taraması"),
    LOGIC("Mantık", "Adım adım analiz ve V8 deterministik doğrulama")
}

@Serializable
enum class AgentTaskStatus(val label: String) {
    PENDING("Bekliyor"),
    IN_PROGRESS("Sürüyor"),
    DONE("Tamamlandı"),
    FAILED("Başarısız")
}

@Serializable
data class AgentTaskItem(
    val id: String,
    val title: String,
    val status: AgentTaskStatus = AgentTaskStatus.PENDING,
    val note: String? = null
)

enum class LoopDecision {
    CONTINUE,
    COMPACT,
    STOP
}

data class PlanApprovalRequest(
    val conversationId: String,
    val profile: AgentProfile,
    val summary: String,
    val tasks: List<AgentTaskItem>
)

data class LoopGuardPrompt(
    val requestId: String,
    val toolName: String,
    val fingerprint: String,
    val repeatCount: Int,
    val previewArgs: String
)

data class BudgetApprovalPrompt(
    val requestId: String,
    val spentUsd: Double,
    val budgetUsd: Double
)

object AgentProfileDetector {
    private val codingKeywords = listOf(
        "kod", "code", "patch", "diff", "refactor", "bug", "hata", "debug",
        "html", "css", "javascript", "kotlin", "python", "java", "sql", "svg",
        "mermaid", "uygulama", "proje", "dosya", "fonksiyon", "class", "script",
        "api", "endpoint", "test", "bileşen", "component", "compose", "webview",
        "workspace", "çalışma alanı", "düzelt", "ekle", "yaz", "oluştur"
    )

    private val researchKeywords = listOf(
        "araştır", "research", "karşılaştır", "compare", "kaynak", "source",
        "güncel", "haber", "news", "belge", "doküman", "rapor", "report",
        "özetle", "summarize", "analiz et", "tara", "trend", "fiyat", "pricing",
        "incele", "nasıl çalışır", "farkları", "benchmark", "sonuçlar"
    )

    private val logicKeywords = listOf(
        "kanıtla", "prove", "ispat", "matematik", "math", "denklem", "equation",
        "algoritma", "algorithm", "hesapla", "calculate", "olasılık", "probability",
        "mantık", "logic", "doğrula", "verify", "karmaşıklık", "complexity",
        "json", "veri doğrula", "optimizasyon", "bulmaca", "puzzle", "simülasyon",
        "formül", "integral", "türev", "matris", "matrix", "istatistik"
    )

    fun detect(userText: String, requested: AgentProfile): AgentProfile {
        if (requested != AgentProfile.AUTO) return requested
        val lower = userText.lowercase(Locale.ROOT)
        if (lower.isBlank()) return AgentProfile.CODING

        val codingScore = countMatches(lower, codingKeywords)
        val researchScore = countMatches(lower, researchKeywords)
        val logicScore = countMatches(lower, logicKeywords)

        return when {
            logicScore > codingScore && logicScore >= researchScore && logicScore > 0 -> AgentProfile.LOGIC
            researchScore > codingScore && researchScore > logicScore -> AgentProfile.RESEARCH
            codingScore > 0 -> AgentProfile.CODING
            else -> AgentProfile.RESEARCH
        }
    }

    private fun countMatches(text: String, keywords: List<String>): Int {
        var score = 0
        for (kw in keywords) {
            if (text.contains(kw)) score++
        }
        return score
    }
}
