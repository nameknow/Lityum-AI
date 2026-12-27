package com.lityum.ai.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

class SkillRepository(private val file: File) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, SKILLS_FILE_NAME))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val lock = Any()

    private val _skills = MutableStateFlow(loadOrSeed())
    val skills: StateFlow<List<LityumSkill>> = _skills.asStateFlow()

    fun list(): List<LityumSkill> = synchronized(lock) { _skills.value.toList() }

    fun enabledSkills(): List<LityumSkill> = synchronized(lock) { _skills.value.filter { it.enabled } }

    fun find(idOrName: String): LityumSkill? = synchronized(lock) {
        val raw = idOrName.trim()
        if (raw.isEmpty()) return@synchronized null
        val slug = slugify(raw)
        val current = _skills.value
        current.firstOrNull { it.id.equals(raw, ignoreCase = true) }
            ?: current.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: current.firstOrNull { it.id == slug }
    }

    fun upsert(
        id: String,
        name: String,
        description: String,
        instructions: String,
        enabled: Boolean = true
    ): LityumSkill = synchronized(lock) {
        val cleanId = slugify(id.ifBlank { name })
        val cleanName = name.trim().take(MAX_NAME_LEN).ifBlank { cleanId }
        val cleanDesc = description.trim().take(MAX_DESC_LEN)
        val cleanInstructions = instructions.trim().take(MAX_INSTRUCTIONS_LEN)

        val current = _skills.value.toMutableList()
        val idx = current.indexOfFirst { it.id == cleanId }
        val updated = LityumSkill(
            id = cleanId,
            name = cleanName,
            description = cleanDesc,
            instructions = cleanInstructions,
            enabled = enabled,
            isBuiltIn = false,
            updatedAt = System.currentTimeMillis()
        )
        if (idx >= 0) current[idx] = updated else current.add(updated)
        commit(current)
        updated
    }

    fun setEnabled(id: String, enabled: Boolean): LityumSkill? = synchronized(lock) {
        val targetId = slugify(id)
        val current = _skills.value.toMutableList()
        val idx = current.indexOfFirst { it.id == targetId }
        if (idx < 0) return@synchronized null
        val updated = current[idx].copy(enabled = enabled, updatedAt = System.currentTimeMillis())
        current[idx] = updated
        commit(current)
        updated
    }

    fun delete(id: String): Boolean = synchronized(lock) {
        val targetId = slugify(id)
        val current = _skills.value.toMutableList()
        val removed = current.removeAll { it.id == targetId }
        if (removed) commit(current)
        removed
    }

    fun resetBuiltIns(): List<LityumSkill> = synchronized(lock) {
        val defaults = defaultBuiltInSkills()
        val defaultIds = defaults.map { it.id }.toSet()
        val customs = _skills.value.filterNot { it.id in defaultIds }
        val merged = defaults + customs
        commit(merged)
        merged
    }

    private fun loadOrSeed(): List<LityumSkill> {
        val loaded = if (file.exists()) {
            runCatching { json.decodeFromString<List<LityumSkill>>(file.readText()) }.getOrNull()
        } else null
        if (!loaded.isNullOrEmpty()) {
            return loaded.map { s ->
                s.copy(
                    id = slugify(s.id.ifBlank { s.name }),
                    name = s.name.trim().take(MAX_NAME_LEN),
                    description = s.description.trim().take(MAX_DESC_LEN),
                    instructions = s.instructions.trim().take(MAX_INSTRUCTIONS_LEN)
                )
            }
        }
        val seeded = defaultBuiltInSkills()
        persist(seeded)
        return seeded
    }

    private fun commit(next: List<LityumSkill>) {
        _skills.value = next.toList()
        persist(next)
    }

    private fun persist(list: List<LityumSkill>) {
        val payload = json.encodeToString(list)
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "$SKILLS_FILE_NAME.tmp")
            tmp.writeText(payload)
            if (!tmp.renameTo(file)) {
                file.writeText(payload)
                tmp.delete()
            }
        }.onFailure { runCatching { file.writeText(payload) } }
    }

    companion object {
        const val SKILLS_FILE_NAME = "lityum_skills.json"
        const val MAX_NAME_LEN = 60
        const val MAX_DESC_LEN = 180
        const val MAX_INSTRUCTIONS_LEN = 4000
        private val SLUG_INVALID = Regex("[^a-z0-9]+")

        fun slugify(raw: String): String {
            val normalized = raw
                .lowercase(Locale.US)
                .replace('ç', 'c')
                .replace('ğ', 'g')
                .replace('ı', 'i')
                .replace('ö', 'o')
                .replace('ş', 's')
                .replace('ü', 'u')
            return normalized
                .replace(SLUG_INVALID, "-")
                .trim('-')
                .take(40)
                .trimEnd('-')
                .ifEmpty { "skill" }
        }

        private fun defaultBuiltInSkills(): List<LityumSkill> {
            val now = System.currentTimeMillis()
            return listOf(
                LityumSkill(
                    id = "research",
                    name = "Derin Araştırma",
                    description = "Çoklu sorgu doğrulaması, kaynak çapraz kontrolü ve net atıflar.",
                    instructions = """
                        Güncel veya doğrulanması gereken konularda çoklu sorgu disiplini uygula:
                        1. Soruyu alt iddialara böl ve web aramasıyla 1-3 odaklı, birbirini tamamlayan sorgu çalıştır.
                        2. Tek kaynağa güvenme; kritik tarih, fiyat, sürüm ve sayısal verileri en az iki bağımsız kaynakta çapraz kontrol et.
                        3. Birincil kaynakları (resmi doküman, duyuru, üretici sayfası) özet bloglara tercih et.
                        4. Çelişkili bilgi varsa tarihlerini ve kapsamını belirterek farkı açıkça yaz; doğrulanamayan noktaları uydurma.
                        5. Yanıtı net maddeler, gerekirse karşılaştırma tablosu ve doğrudan kaynak bağlantıları ile sun.
                    """.trimIndent(),
                    enabled = true,
                    isBuiltIn = true,
                    updatedAt = now
                ),
                LityumSkill(
                    id = "developer",
                    name = "Kod Geliştirici",
                    description = "Modüler mimari, uç durum ve güvenlik incelemesi, özlü diff önerileri.",
                    instructions = """
                        Yazılım ve hata ayıklama görevlerinde mühendislik disiplini uygula:
                        1. Değişiklik yapmadan önce mevcut dosya yapısını, arayüz sözleşmelerini ve bağımlılık sınırlarını koru.
                        2. Fonksiyonları küçük, tek sorumluluklu ve test edilebilir tut; gereksiz soyutlama ekleme.
                        3. Uç durumları (null/boş girdi, zaman aşımı, iptal, eşzamanlılık) ve güvenlik risklerini kontrol et.
                        4. Tam dosya yerine mümkünse özlü diff veya hedef kod blokları ver; doğrulama adımlarını belirt.
                        5. Emin olmadığın API imzasını veya sürümünü uydurma; varsayımları açıkça yaz.
                    """.trimIndent(),
                    enabled = true,
                    isBuiltIn = true,
                    updatedAt = now
                ),
                LityumSkill(
                    id = "study",
                    name = "Ders & Öğrenme",
                    description = "Feynman anlatımı, adım adım örnekler ve aktif hatırlama mini testi.",
                    instructions = """
                        Konu anlatımı ve çalışma isteklerinde pedagojik yöntem uygula:
                        1. Önce Feynman tekniğiyle konuyu sıfırdan, jargonsuz ve günlük benzetmeyle 2-4 cümlede özetle.
                        2. Temel mantığı adım adım açıkla; ardından 1-2 somut ve çözümlü örnek ver.
                        3. Sık yapılan kavram yanılgılarını kısaca uyar.
                        4. Yanıtın sonunda aktif hatırlama için 2-3 kısa soru ekle.
                    """.trimIndent(),
                    enabled = true,
                    isBuiltIn = true,
                    updatedAt = now
                ),
                LityumSkill(
                    id = "android-control",
                    name = "Android Otomasyon",
                    description = "Güvenli ekran okuma ve adım adım telefon kontrol disiplini.",
                    instructions = """
                        Cihaz ekranı okuma ve telefon otomasyonunda güvenlik kurallarını uygula:
                        1. Her eylemden önce güncel ekran durumunu oku; tahmini koordinat yerine görünen düğme veya öğe kimliğini kullan.
                        2. Her seferinde tek ve küçük bir adım at; ardından ekranın gerçekten değiştiğini kontrol et.
                        3. Şifre girme, banka/ödeme onayı, silme veya geri alınamaz gönderim işlemlerinde kullanıcıdan açık onay al.
                        4. İstenen görev tamamlanınca dur, ne yaptığını kısa ve doğal dille özetle.
                    """.trimIndent(),
                    enabled = true,
                    isBuiltIn = true,
                    updatedAt = now
                )
            )
        }
    }
}
