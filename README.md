# Sparky TV ve Sparky Link

- `tv/`: Android TV / Google TV / TV box için kumandalı oynatıcı.
- `link/`: Telefondaki link defteri ve kumanda.

Aktarım ev ağında, 6 haneli kodla eşleştikten sonra yapılır (şifrelenmemiş HTTP; güvendiğiniz ağda kullanın).
İmzalama anahtarı herkese açık AOSP test anahtarıdır; yalnızca deneme içindir.
Yerel testler: `sh test/run.sh`

## Afişler

Sparky Browser'dan aktarılan film/dizi linklerinde TMDB afişi, yılı, puanı ve özeti gösterilir. Görseller yalnızca image.tmdb.org adresinden alınır.

This product uses the TMDB API but is not endorsed or certified by TMDB.

Sparky TV film ve dizilerde kaldığı yeri hatırlar ve yeniden açıldığında "Devam et / Baştan başlat" diye sorar. Canlı yayınlarda ve 2 dakikadan kısa videolarda kayıt tutulmaz; sona gelinen kayıt silinir.
