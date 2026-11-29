package com.darkness.sparkybrowser;

public class MediaDetectTest {
    static int count;
    static void is(Object got, Object want, String what) {
        count++;
        if (got == null ? want != null : !got.equals(want)) throw new AssertionError(what + ": " + got);
    }
    static String response(String type, String body) {
        byte[] b = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return MediaDetect.typeFromResponse(type, b, b.length);
    }
    public static void main(String[] args) {
        is(MediaDetect.typeFromUrl("https://a.test/x/index.M3U8?t=1"), "M3U8", "uzantı");
        is(MediaDetect.typeFromUrl("https://a.test/play?src=b.m3u8"), "M3U8", "sorguda");
        is(MediaDetect.typeFromUrl("https://a.test/seg1.ts"), null, "parça");
        is(MediaDetect.typeFromUrl("https://a.test/stream/live"), null, "uzantısız");
        is(response("text/plain", "#EXTM3U\n"), "M3U8", "içerik");
        is(response(null, "﻿\n#EXTM3U"), "M3U8", "BOM");
        is(response("application/vnd.apple.mpegurl", "<html>hata</html>"), null, "yanlış başlık");
        is(response("application/x-mpegURL", ""), "M3U8", "gövdesiz");
        is(response("application/dash+xml", "<MPD/>"), "MPD", "dash");
        is(response("text/html", "<html>"), null, "sayfa");
        is(MediaDetect.worthChecking("https://a.test/hls/abc", null), true, "ipucu");
        is(MediaDetect.worthChecking("https://a.test/v/abc", "application/vnd.apple.mpegurl, */*"), true, "accept");
        is(MediaDetect.worthChecking("https://hls.a.test/v/abc", null), false, "yalnız sunucu adında");
        is(MediaDetect.worthChecking("https://a.test/manifest.json", null), false, "statik");
        is(MediaDetect.worthChecking("https://a.test/master.js", null), false, "betik");
        is(MediaDetect.worthChecking("https://a.test/api/user", null), false, "ilgisiz");
        is(MediaDetect.excluded("https://rr1.googlevideo.com/videoplayback?x"), true, "youtube");
        is(MediaDetect.excluded("https://notyoutube.com.test/a"), false, "benzer ad");
        is(MediaDetect.key("HTTPS://A.test:443/P/x.m3u8?q=1&_=123#t"), "https://a.test/P/x.m3u8?q=1", "anahtar");
        is(MediaDetect.key("http://a.test:8080?_=1"), "http://a.test:8080/", "kapı");
        is(MediaDetect.key("https://a.test/x?id=1").equals(MediaDetect.key("https://a.test/x?id=2")), false, "farklı yayın");
        is(MediaDetect.merge("VIDEO", "M3U8"), "M3U8", "yükselt");
        is(MediaDetect.merge("M3U8", "VIDEO"), "M3U8", "koru");
        is(MediaDetect.merge("MP4", "VIDEO"), "MP4", "uzantı kalır");
        is(MediaDetect.foundBy(MediaDetect.NETWORK | MediaDetect.PAGE | MediaDetect.VERIFIED), "ağ + sayfa • içerik doğrulandı", "etiket");
        System.out.println("Tamam: " + count + " medya tanıma kontrolü");
    }
}
