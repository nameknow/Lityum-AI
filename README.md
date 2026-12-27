# Lityum AI

Android üzerinde çalışan, kendi API anahtarını getirdiğin (BYOK) çoklu sağlayıcılı kişisel yapay zekâ asistanı.

## Öne Çıkan Özellikler
- **7 API Sağlayıcısı:** Gemini, Anthropic, DeepSeek, OpenAI, Groq, OpenRouter ve Hugging Face (Android Keystore + AES-256-GCM şifreli anahtar kasası).
- **Lityum Skills v2 (`/` Komutları & Model-Tetikli Beceriler):** `MODEL_AUTO` ve sıfır token maliyetli `SLASH_ONLY` modları; sohbette `/slug` otomatik tamamlama şeridiyle anında beceri çağırma ve sol menüdeki **Beceriler** ekranından veya sohbet içinden yönetim.
- **SQLite FTS5 + L0/L1/L2 Katmanlı Hafıza:** Yerel `SQLiteOpenHelper` + FTS5 tam metin arama (otomatik sohbet indeksleme, zamansal güncelleme/superseding), bağlama yalnızca kompakt L0 özeti yükleyip ihtiyaç anında L1/L2 detayını okuma ve **Ayarlar** ekranında yapılandırılmış hafıza yönetimi.
- **Uzak MCP İstemcisi (Streamable HTTP):** JSON-RPC 2.0 + SSE akışı, `Mcp-Session-Id` oturum takibi, Keystore ile şifreli Bearer token saklama, 2 katmanlı tembel araç keşfi (`list_tools` / `inspect` / `call`), `WebUrlGuard` güvenliği, sohbet içi **Onay Kartı** (`ALWAYS_ASK`) ve **MCP** ekranı.
- **Belge & Görsel Desteği:** Galeriden görsel ekleme, AI görsel üretimi ve `+` menüsünden **PDF, TXT, Markdown ve kod dosyası** yükleme (taranmış PDF'lerde otomatik ilk sayfa görsel önizleme desteği).
- **Akıllı Web Araması & Maliyet Takibi:** Canlı web araması, tıklanabilir kaynak çipleri, her yanıt altında token/USD maliyeti ve Ayarlar ekranında harcama özeti.

## Mimari & Derleme
- Tek `:app` Gradle modülü, `Kotlin + Jetpack Compose` (`compileSdk = 37`, `minSdk = 26`, Gradle `9.6.0`, AGP `9.5.3`, sıfır ek üçüncü parti bağımlılık).
- GitHub Actions her push'ta `gradle testDebugUnitTest assembleDebug --no-daemon` çalıştırarak birim testlerini doğrular ve Debug APK üretir.
