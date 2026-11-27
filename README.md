# Sesli Bildirim

Telefona gelen **cevapsız çağrıları, mesajları ve diğer bildirimleri otomatik sesli okuyan** Android uygulaması.

- Ekran kapalı ve kilitliyken de çalışır.
- **İnternet izni yok.** Hiçbir veri telefondan çıkamaz, Gemini/Google gizlilik kısıtına takılmaz.
- Konuşma, telefondaki Türkçe ses motoruyla yapılır (sesi bir kere indirmek yeterli, sonra internetsiz çalışır).
- Cevapsız çağrıyı 3 dakikada bir, en çok 3 kez hatırlatır (bildirim silinince durur).
- Telefon çalarken veya görüşmedeyken susar, bitince okur.
- Ekrandaki büyük düğme: "Bekleyen bildirimleri oku".

## 1) APK'yı oluşturma (2 yoldan biri)

### A) GitHub ile (bilgisayara bir şey kurmadan)
1. github.com'da ücretsiz hesap açın, yeni bir **boş depo** (repository) oluşturun.
2. Bu klasörün **tüm içeriğini** (gizli `.github` klasörü dahil) depoya yükleyin.
   - `.github` yüklenmezse: "Add file > Create new file" ile `.github/workflows/build.yml` adıyla oluşturup içeriğini yapıştırın.
3. Depoda **Actions** sekmesini açın, "APK derle" çalışmasının bitmesini bekleyin (3-5 dk).
4. Çalışmaya tıklayın, en alttaki **SesliBildirim-apk** dosyasını indirin. Zip'in içinde `app-debug.apk` var.

### B) Android Studio ile
1. Android Studio'yu açın, **Open** ile bu klasörü seçin, senkronizasyon bitsin.
2. **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

## 2) Müşterinin telefonuna kurulum
1. `app-debug.apk` dosyasını telefona gönderin, açın, "bu kaynaktan yüklemeye izin ver" deyin.
2. **Android 13 ve üstü:** Ayarlar > Uygulamalar > Sesli Bildirim > sağ üst ⋮ > **Kısıtlanmış ayarlara izin ver**.
   (Bunu yapmazsanız bildirim erişimi düğmesi gri kalır.)
3. Uygulamayı açın:
   - **1. Bildirim erişimini aç** > Sesli Bildirim'i açın.
   - **2. Pil kısıtlamasını kaldır** > İzin verin. (Samsung: Pil > "Sınırsız". Xiaomi/Oppo: "Otomatik başlat" açın.)
   - **3. Türkçe sesi kontrol et / indir** > Türkçe ses verisini indirin (tek seferlik internet).
   - **4. Test** > Telefon konuşmalı.
4. Sağlam test: telefona bir mesaj atın ve bir çağrıyı cevapsız bırakın.

## Ayarlar
- **Sadece arama ve mesajları oku:** diğer uygulamaların bildirimlerini susturur.
- **Konuşma hızı:** kaydırıcıyla ayarlanır.

## Bilinen sınırlar
- Telefon üreticisi uygulamayı arka planda öldürürse okuma durur. Pil ve otomatik başlatma ayarları bu yüzden önemli.
- Bildirim metni kilit ekranında gizli olsa bile uygulama tam metni okur. Müşterinin bilgisi ve onayı olmalı.
- Bu proje yazıldığı ortamda derlenemedi; ilk derlemede çıkan bir hata olursa log'u bana gönderin, düzeltirim.
