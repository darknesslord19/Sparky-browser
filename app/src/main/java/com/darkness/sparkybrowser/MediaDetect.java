package com.darkness.sparkybrowser;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/** Medya tanıma, doğrulama ve tekrar ayıklama kuralları. Android'e bağlı değildir. */
final class MediaDetect {
    /** Bir adresi hangi yöntemlerin gördüğü. */
    static final int NETWORK = 1, PAGE = 2, WORKER = 4, VERIFIED = 8;
    private static final String[] TYPES = {"m3u8", "mpd", "mp4", "m4v", "webm", "mkv", "mov", "mp3", "m4a", "aac", "ogg", "flac"};
    /** Bu uzantılar için içerik sorgusu yapılmaz. */
    private static final Pattern STATIC = Pattern.compile(
        ".*\\.(js|mjs|css|map|png|jpe?g|gif|webp|avif|svg|ico|woff2?|ttf|otf|json|webmanifest|html?|xml|txt|vtt|srt|key|wasm|pdf|zip|apk|ts|m4s)$");
    private static final String[] HINTS = {"m3u8", "mpegurl", "playlist", "manifest", "master", "hls"};

    private static String path(String url) {
        String s = url.split("[?#]", 2)[0];
        int scheme = s.indexOf("://");
        int slash = s.indexOf('/', scheme < 0 ? 0 : scheme + 3);
        return slash < 0 ? "" : s.substring(slash).toLowerCase(Locale.ROOT);
    }
    /** Adresten tür; anlaşılamıyorsa null. */
    static String typeFromUrl(String url) {
        String path = path(url);
        if (path.endsWith(".ts") || path.endsWith(".m4s")) return null;
        for (String e : TYPES) if (path.endsWith("." + e)) return e.toUpperCase(Locale.ROOT);
        return url.toLowerCase(Locale.ROOT).contains(".m3u8") ? "M3U8" : null;
    }
    /** Dosyanın başı #EXTM3U mu? UTF-8 işareti ve baştaki boşluk sayılmaz. */
    static boolean isPlaylist(byte[] head, int length) {
        int i = 0;
        if (length >= 3 && (head[0] & 0xFF) == 0xEF && (head[1] & 0xFF) == 0xBB && (head[2] & 0xFF) == 0xBF) i = 3;
        while (i < length && (head[i] == ' ' || head[i] == '\t' || head[i] == '\r' || head[i] == '\n')) i++;
        return length - i >= 7 && new String(head, i, 7, StandardCharsets.US_ASCII).equals("#EXTM3U");
    }
    /**
     * Yanıtın türü. #EXTM3U ile başlayan her içerik M3U8'dir. Sunucu mpegurl dese de içerik
     * boş olmayan başka bir şeyse (ör. hata sayfası) kabul edilmez.
     */
    static String typeFromResponse(String contentType, byte[] head, int length) {
        if (isPlaylist(head, length)) return "M3U8";
        String c = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (c.contains("mpegurl")) return length == 0 ? "M3U8" : null;
        return c.contains("dash+xml") ? "MPD" : null;
    }
    /** YouTube yayınları için ek tanıma yapılmaz. */
    static boolean excluded(String url) {
        String host;
        try { host = new URI(url.split("[?#]", 2)[0]).getHost(); }
        catch (java.net.URISyntaxException e) { return true; }
        if (host == null) return true;
        host = host.toLowerCase(Locale.ROOT);
        for (String d : new String[]{"youtube.com", "youtube-nocookie.com", "googlevideo.com", "youtu.be"})
            if (host.equals(d) || host.endsWith("." + d)) return true;
        return false;
    }
    /** Uzantısından anlaşılmayan bir ağ isteğinin içeriğine bakmaya değer mi? */
    static boolean worthChecking(String url, String accept) {
        if (!url.regionMatches(true, 0, "http", 0, 4) || typeFromUrl(url) != null || STATIC.matcher(path(url)).matches() || excluded(url))
            return false;
        if (accept != null && accept.toLowerCase(Locale.ROOT).contains("mpegurl")) return true;
        String lower = url.toLowerCase(Locale.ROOT);
        int scheme = lower.indexOf("://"), slash = lower.indexOf('/', scheme + 3);
        // Sunucu adındaki "hls." gibi parçalar sayılmaz.
        String rest = slash < 0 ? "" : lower.substring(slash);
        for (String h : HINTS) if (rest.contains(h)) return true;
        return false;
    }
    static final class Checked {
        /** finalUrl: yönlendirmelerden sonra ulaşılan adres. */
        final String type, finalUrl;
        Checked(String type, String finalUrl) { this.type = type; this.finalUrl = finalUrl; }
    }
    /**
     * Adresin ilk baytlarını çerezsiz ister: yalnızca Referer ve User-Agent gönderilir.
     * Oturum gerektiren adresler bu yüzden doğrulanamaz. Tür anlaşılamazsa null.
     */
    static Checked check(String url, String referer, String agent) {
        try {
            for (int hop = 0; hop < 5; hop++) {
                URL u = new URL(url);
                if (!u.getProtocol().equals("http") && !u.getProtocol().equals("https")) return null;
                HttpURLConnection c = (HttpURLConnection) u.openConnection();
                try {
                    c.setConnectTimeout(8000); c.setReadTimeout(8000);
                    c.setInstanceFollowRedirects(false); c.setUseCaches(false);
                    if (referer != null) c.setRequestProperty("Referer", referer);
                    if (agent != null) c.setRequestProperty("User-Agent", agent);
                    int code = c.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String next = c.getHeaderField("Location");
                        if (next == null) return null;
                        url = new URL(u, next).toString();
                        if (excluded(url)) return null;
                        continue;
                    }
                    if (code != 200 && code != 206) return null;
                    byte[] head = new byte[512];
                    int length = 0, n;
                    try (InputStream in = c.getInputStream()) {
                        while (length < head.length && (n = in.read(head, length, head.length - length)) > 0) length += n;
                    }
                    String type = typeFromResponse(c.getContentType(), head, length);
                    return type == null ? null : new Checked(type, url);
                } finally { c.disconnect(); }
            }
        } catch (IOException | RuntimeException e) { return null; }
        return null;
    }
    /**
     * Aynı yayını tek kayıtta toplayan anahtar: parça (#), varsayılan kapı ve
     * "_=sayı" önbellek kırıcısı yok sayılır. Diğer sorgu değerleri ayrı yayın olabilir.
     */
    static String key(String url) {
        int hash = url.indexOf('#');
        if (hash >= 0) url = url.substring(0, hash);
        int scheme = url.indexOf("://");
        if (scheme < 0) return url;
        int end = scheme + 3;
        while (end < url.length() && url.charAt(end) != '/' && url.charAt(end) != '?') end++;
        String origin = url.substring(0, end).toLowerCase(Locale.ROOT), rest = url.substring(end);
        if (origin.startsWith("http:") && origin.endsWith(":80")) origin = origin.substring(0, origin.length() - 3);
        if (origin.startsWith("https:") && origin.endsWith(":443")) origin = origin.substring(0, origin.length() - 4);
        if (!rest.startsWith("/")) rest = "/" + rest;
        int q = rest.indexOf('?');
        if (q < 0) return origin + rest;
        StringBuilder kept = new StringBuilder();
        for (String part : rest.substring(q + 1).split("&"))
            if (!part.isEmpty() && !part.matches("_=\\d+")) kept.append(kept.length() == 0 ? "?" : "&").append(part);
        return origin + rest.substring(0, q) + kept;
    }
    private static int strength(String type) {
        return type.equals("M3U8") || type.equals("MPD") ? 2 : type.equals("VIDEO") || type.equals("AUDIO") ? 0 : 1;
    }
    /** İki yöntem farklı tür bildirirse daha kesin olan kalır. */
    static String merge(String old, String found) { return strength(found) > strength(old) ? found : old; }
    static String foundBy(int sources) {
        StringBuilder s = new StringBuilder();
        if ((sources & NETWORK) != 0) s.append("ağ");
        if ((sources & PAGE) != 0) s.append(s.length() > 0 ? " + " : "").append("sayfa");
        if ((sources & WORKER) != 0) s.append(s.length() > 0 ? " + " : "").append("service worker");
        if ((sources & VERIFIED) != 0) s.append(s.length() > 0 ? " • " : "").append("içerik doğrulandı");
        return s.toString();
    }
}
