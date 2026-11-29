# Sparky Browser
Android WebView tabanlı, tek uygulamada birden çok tarayıcı (Browser++).
APK: Releases bölümünden indirilir. İmza için herkese açık AOSP test anahtarı kullanılır (yalnızca test amaçlı).

## Link listem

- Media Sniffer kartındaki bağlantı simgesi linki listeye ekler. Gizli sekmede kayıt yapılmaz.
- Listeye menüde **Daha → Link listem** ile (ayrıca menünün alt çubuğundaki bağlantı düğmesiyle) ulaşılır. Her tarayıcının listesi ayrıdır.
- Seçilen linkler aynı Wi‑Fi'deki Sparky TV'ye aktarılır (6 haneli kodla bir kez eşleşme). Yalnızca ad, link, tür, kategori ve varsa afiş bilgisi gönderilir.
- Eşleştikten sonra Link listem ekranındaki **Kumanda** düğmesi Sparky TV'yi yönetir: ilerleme çubuğu, 10 sn atlama, ses ve yön tuşları (sarma ve ses için güncel Sparky TV gerekir).
- **Yedekle / Geri yükle:** liste ve kategoriler `İndirilenler/Sparky browser` klasörüne kaydedilir. Geri yüklerken mevcut listeyle birleştirilebilir ya da liste değiştirilebilir. Dosya şifresizdir; TMDB anahtarı ve TV eşleşmesi yedeğe girmez.
- **TMDB afişleri:** Link listem'deki **TMDB ayarla** ile kendi anahtarını girersen film/dizi afişleri aranır; afiş, yıl, puan ve özet de TV'ye aktarılır. Aranan adlar TMDB'ye gönderilir.
- This product uses the TMDB API but is not endorsed or certified by TMDB.
- Testler: `sh test/run.sh`

## Media Sniffer

Ağ istekleri (`shouldInterceptRequest`, service worker dinleyicisi) ve tüm çerçevelerde çalışan sayfa betiği birlikte kullanılır; sonuçlar tek listede birleştirilir. HLS yalnızca uzantıdan değil, içerik türünden ve `#EXTM3U` başlangıcından da tanınır. Uzantısız ve adında ipucu olan adresler çerezsiz küçük bir istekle doğrulanır (sayfa başına en çok 20; gizli sekmede yapılmaz). DRM veya erişim koruması aşılmaz; YouTube için ek tanıma yapılmaz.

Yakalanamayabilecekler: DRM korumalı yayınlar, WebRTC/WebSocket ile gelen yayınlar, manifest adresi olmayan `blob:` videolar, service worker önbelleğinden ağa çıkmadan dönen yanıtlar, web worker veya service worker içinde istenen ve adresinde ipucu olmayan uzantısız listeler, oturum çerezi isteyen ve sayfa betiğinin görmediği adresler, POST ile istenen ve betiğin göremediği listeler.
