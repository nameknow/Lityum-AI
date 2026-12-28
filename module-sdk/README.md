# Lityum AI Modül SDK (`.lityum-mod`)

Lityum AI, dışarıda geliştirdiğiniz deterministik motorları (`.lityum-mod` veya `.zip`) cihaz içinde izole bir V8 JS/WASM sandbox'ında çalıştırır. Yapay zeka yalnızca küçük JSON parametrelerini gönderir; ağır hesaplama cihazda sıfır ek tokenla tamamlanır.

## Paket Yapısı

Bir `.lityum-mod` dosyası standart bir ZIP arşividir:

```text
kredi_motoru.lityum-mod
├── manifest.json   # Zorunlu: kimlik, açıklama, giriş şeması
├── engine.js       # Zorunlu: global run(params) fonksiyonu
└── core.wasm       # İsteğe bağlı: Rust/Go/C ile derlenmiş WASM motoru
```

## 1. `manifest.json`

```json
{
  "id": "kredi_motoru",
  "name": "Kredi Hesaplayıcı",
  "version": "1.0.0",
  "description": "Kredi tutarı, aylık faiz ve vadeye göre taksit tablosu hesaplar.",
  "entry": "engine.js",
  "timeoutMs": 5000,
  "inputSchema": {
    "type": "object",
    "properties": {
      "principal": { "type": "number", "description": "Ana para (TL)" },
      "monthlyRate": { "type": "number", "description": "Aylık faiz oranı (ör. 0.035)" },
      "months": { "type": "integer", "description": "Vade (ay)" }
    },
    "required": ["principal", "monthlyRate", "months"]
  }
}
```

## 2. `engine.js`

Dosya global kapsamda `run(params)` (senkron veya `async`) fonksiyonunu tanımlamalı ve JSON nesnesi veya metin döndürmelidir:

```javascript
function run(params) {
  const P = Number(params.principal || 0);
  const r = Number(params.monthlyRate || 0);
  const n = Number(params.months || 1);
  if (P <= 0 || n <= 0) return { ok: false, error: "Geçersiz giriş." };
  const payment = r === 0 ? P / n : (P * r * Math.pow(1 + r, n)) / (Math.pow(1 + r, n) - 1);
  const total = payment * n;
  return {
    ok: true,
    monthlyPayment: Number(payment.toFixed(2)),
    totalPayment: Number(total.toFixed(2)),
    totalInterest: Number((total - P).toFixed(2))
  };
}
```

### İsteğe Bağlı Rust / Go / C (WASM) Kullanımı

`manifest.json` içine `"wasmFile": "core.wasm"` eklediğinizde `engine.js` içinde şu şekilde yükleyebilirsiniz:

```javascript
async function run(params) {
  const wasmBytes = await lityum.loadWasm();
  const { instance } = await WebAssembly.instantiate(wasmBytes, {});
  const out = instance.exports.compute(Number(params.x || 0));
  return { ok: true, result: out };
}
```

## 3. Paketleme ve Lityum AI'a Ekleme

```bash
zip -j kredi_motoru.lityum-mod manifest.json engine.js
```

1. `.lityum-mod` (veya `.zip`) dosyasını telefona aktarın.
2. Lityum AI → Sol menü → **Modüller** → **İçe Aktar** düğmesine dokunup dosyayı seçin.
3. Kart üzerindeki **Oynat** ikonuyla token harcamadan test edin, ardından sohbette doğrudan kullanın.
