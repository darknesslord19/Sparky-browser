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
