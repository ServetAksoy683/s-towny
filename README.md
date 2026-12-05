# S-Towny (v2.0.0)

Paper 1.21.4 • Java 21 • Kasaba → Krallık → Kraliyet. Komutlar `/st ...`

## Yenilikler
- **squaremap** entegrasyonu (Dynmap kaldırıldı): birleşik sınır çizgisi, hover/click bilgi, spawn işareti, krallık/kraliyet rengi.
- **Scoreboard**: Profil (Kasaba/Krallık/Kraliyet, Vergi, Savaş Durumu, Bakiye, W Coin, Seviye) + İstatistikler (Arazi Boyutu, Öldürme, Ölüm – sadece Towny).
- **Savaş** `/st war <oyuncu>`: 24 saat hazırlık → bayrakla fetih (sol tık, boss bar sayaç) → bloklar eski haline döner.
- **Seviye 1-200** (`/st seviye`, `/st gunluk`, `/st gorev`), **Meslekler** (`/st meslekler`: Madenci, Oduncu, Çiftçi, max 10).
- **Ekonomi**: Towny bakiyesi (S-Towny'nin kendi ekonomisi) + W Coin (Vault/Essentials). `/st sell hand|inventory` → Towny bakiyesi, `/sell` → W Coin.
- **Market** (`/st market`), **sandık mağazası** (`/st shop create <fiyat>`), `/st pay`, `/st bakiye`.
- **Envanter ayrımı**: Towny dünyası ayrı envanter/ender sandığı/XP. Kasa dünyasında (config: crate-worlds) kazanılan eşyalar Towny'ye geçebilir.

## Admin komutları
`/st odul para|esya|komut|aciklama|sil <seviye> ...` • `/st market add|remove` • `/st eco give|take|set` • `/st war bitir <kasaba>` • `/st kasa` (eldeki eşyayı kasa eşyası yap)

Derleme: `mvn clean package` veya GitHub Actions (push → Artifacts).

## v2.1 notlari
- Kademeler arazi büyüdükçe otomatik: Kasaba → Krallık (20 chunk) → Kraliyet (50) → Ülke (100, maks). `/st create town <ad>` dışında komut yok. Ayar: `tiers:` ve `claim:`.
- Vergi/bakım her 2 MC gününde; ödenmezse 3 MC günü sonra kasaba silinir. Bakım kasadan, yetmezse başkanın bakiyesinden (çevrimdışı da) alınır.
- Meslek seçimi/ayrılma: `/st meslekler`. XP çubuğunda (kalp/yemek üstü) S-Towny seviyesi görünür.
- Mağaza: `/st shop create [isim]` → ayar menüsü (çok ürün, fiyat +/-, aç/kapat, istatistik).
- Test: `/st wartest <oyuncu>` (admin) savaşı beklemeden başlatır.
