# Lityum AI

Android üzerinde çalışan, kendi API anahtarını getirdiğin (BYOK) çoklu sağlayıcılı kişisel yapay zekâ asistanı.

## Öne Çıkan Özellikler
- **7 API Sağlayıcısı:** Gemini, Anthropic, DeepSeek, OpenAI, Groq, OpenRouter ve Hugging Face (Android Keystore + AES-256-GCM şifreli anahtar kasası).
- **Lityum Skills (Beceri Sistemi):** Yerleşik ve özel beceriler; sol menüdeki **Beceriler** ekranından yönetilebilir veya sohbet içinde yapay zekâdan yeni beceri oluşturması/düzenlemesi istenebilir.
- **Belge & Görsel Desteği:** Galeriden görsel ekleme, AI görsel üretimi ve `+` menüsünden **PDF, TXT, Markdown ve kod dosyası** yükleme (taranmış PDF'lerde otomatik ilk sayfa görsel önizleme desteği).
- **Akıllı Web Araması & Kaynak Çipleri:** Gerektiğinde 1–3 odaklı sorguyla canlı web araması, tıklanabilir kaynak çipleri ve SSRF/yerel ağ güvenlik kalkanı (`WebUrlGuard`).
- **Güvenli Telefon Kontrolü & Gemini Köprüsü:** Erişilebilirlik Servisi üzerinden ekran okuma/otomasyon, bankacılık/şifre yöneticisi uygulamaları için hassas uygulama kalkanı (`PhoneActionGuard`) ve uygulama içi onay kartıyla Gemini görev aktarımı.
- **Maliyet & Token Takibi:** Her yanıt altında model, token ve tahmini USD maliyeti; Ayarlar ekranında Bugün / Bu Ay / Toplam BYOK harcama özeti.

## Mimari & Derleme
- Tek `:app` Gradle modülü, `Kotlin + Jetpack Compose` (`compileSdk = 37`, `minSdk = 26`, Gradle `9.6.0`, AGP `9.5.3`).
- GitHub Actions her push'ta Debug APK üretir; `gradle testDebugUnitTest assembleDebug --no-daemon` ile birim testleri ve APK birlikte doğrulanabilir.
