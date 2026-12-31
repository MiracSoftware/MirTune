# MirTune

Android telefonun **kendi hoparlörü** için sistem geneli ekolayzer. Root ve ekran kaydı gerekmez.

## Özellikler
- 10 bantlı ekolayzer, bas gücü ve hoparlörü koruyan sınırlar
- Müzik, Film ve Oyun modları; Ev ve Açık hava ayarı
- Mikrofonla otomatik kalibrasyon
- 3B ses: iki hoparlöre farklı tizlerle daha geniş duyum (gerçek çevresel ses değil)
- Adlandırılabilen kendi ön ayarların
- Titreşimli bas: kick ve 808 için ayrı titreşim
- Telefon destekliyorsa hoparlörde sanal surround (Galaxy S24 Ultra desteklemiyor)
- Hızlı panel tuşu (basılı tutunca küçük menü)
- Uygulama içinden güncelleme

## Gereksinim
Android 17 (API 37) veya üstü. Galaxy S24 Ultra'ya göre ayarlanmıştır; başka telefonlarda denenmemiştir.

## Kurulum
1. [Son sürüm](../../releases/latest) sayfasından `.apk` dosyasını indir.
2. Dosyayı aç, Android isterse bu kaynaktan kuruluma izin ver.
3. MirTune'u aç ve sağ üstteki anahtarla etkinleştir.

Sonraki sürümlerde uygulama "Yeni sürüm" kartı gösterir; **Güncelle** yeterlidir.

## Kaynaktan derleme
Android Studio ve Android SDK 37 gerekir.

```
./gradlew assembleDebug testDebugUnitTest
```

Kendi derlediğin APK başka bir anahtarla imzalanır; yayınlanan sürümün üzerine kurulamaz.

## Sınırlar
- Telefon hoparlörü derin basları fiziksel olarak veremez.
- Sanal surround gerçek 5.1 veya Dolby Atmos değildir.
- Koruma sınırları riski azaltır, garanti vermez. Kendi sorumluluğunda kullan.

## Lisans
Kod [MIT](LICENSE) lisanslıdır. Arka plan görseli (`res/drawable-nodpi/bg.jpg`) bu lisansa dahil değildir; hakları sahibine aittir.
