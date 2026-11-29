# Sparky Browser
Android WebView tabanlı, tek uygulamada birden çok tarayıcı (Browser++).
APK: Releases bölümünden indirilir. İmza için herkese açık AOSP test anahtarı kullanılır (yalnızca test amaçlı).

## Link listem

- Media Sniffer kartındaki bağlantı simgesi linki listeye ekler. Gizli sekmede kayıt yapılmaz.
- Listeye menüde **Daha → Link listem** ile (ana ekranda doğrudan menüden) ulaşılır. Her tarayıcının listesi ayrıdır.
- Seçilen linkler aynı Wi‑Fi'deki Sparky TV'ye aktarılır (6 haneli kodla bir kez eşleşme). Yalnızca ad, link, tür ve kategori gönderilir.
- Eşleştikten sonra Link listem ekranındaki **Kumanda** düğmesi Sparky TV'yi yönetir.
- Testler: `sh test/run.sh`
