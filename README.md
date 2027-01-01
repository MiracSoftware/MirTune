# MirTune

Android telefonun **kendi hoparlörü** için sistem geneli ekolayzer. Root ve ekran kaydı gerekmez.

## Özellikler
- 10 bantlı ekolayzer, bas gücü ve hoparlörü koruyan sınırlar
- Müzik, Film ve Oyun modları; Ev ve Açık hava ayarı
- Mikrofonla otomatik kalibrasyon
- 3B ses: iki hoparlöre farklı tizler ve çalan uygulamanın oturumuna çevresel yankı (gerçek 5.1 değil)
- Adlandırılabilen kendi ön ayarların
- Titreşim: Kick, Sub bas, Davul, Gitar, Vokal kaynakları (birden fazlası seçilebilir)
- Sub bas titreşimi müzikteki perdeyi izler (varsayılan 36–56 Hz; motor bu hızda vurur)
- Motor varsayılan olarak ölçülen tam gücünün %85'ini geçmez; istenirse 1 saatliğine %100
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

## Sub bas ve yankı için isteğe bağlı izin
Telefonun hoparlör yolu, genel ses içindeki sub bası siler; yankı da genel karışımda duyulmaz. Bu ikisi çalan
uygulamanın kendi ses oturumunda çalışır. Bazı çalarlar oturumunu kendisi bildirir. YouTube gibi bildirmeyenler için
USB hata ayıklama açıkken bilgisayardan bir kez şu komut verilir:

```
adb shell pm grant com.mir.mirtune android.permission.DUMP
```

Sonra MirTune'u kapatıp aç. Bu izin uygulamanın sistem dökümlerini okuyabilmesi demektir; MirTune yalnızca ses
dökümünden oturum numaralarını okur. Geri almak için `grant` yerine `revoke` yaz. İzin verilmezse kick titreşimi
genel karışımdan çalışır.

## Kaynaktan derleme
Android Studio ve Android SDK 37 gerekir.

```
./gradlew assembleDebug testDebugUnitTest
```

Kendi derlediğin APK başka bir anahtarla imzalanır; yayınlanan sürümün üzerine kurulamaz.

## Sınırlar
- Telefon hoparlörü derin basları fiziksel olarak veremez.
- Sanal surround ve 3B ses gerçek 5.1 veya Dolby Atmos değildir.
- Titreşim motorunun kendi frekansı değiştirilemez; sub basın perdesi vuruş sıklığıyla verilir.
- Gitar, davul ve vokal karışık sesten yaklaşık olarak ayrılır; birbirine karışabilir.
- Koruma sınırları riski azaltır, garanti vermez. Kendi sorumluluğunda kullan.

## Lisans
Kod [MIT](LICENSE) lisanslıdır. Arka plan görseli (`res/drawable-nodpi/bg.jpg`) bu lisansa dahil değildir; hakları sahibine aittir.
