package com.darkness.sparkybrowser;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Link listesinin Android'den bağımsız kuralları: link denetimi, adlandırma ve kategoriler. */
final class LinkBook {
    static final String[] DEFAULTS = {"Film", "Dizi", "Spor", "Haber", "Belgesel", "Çocuk", "Kamera"};
    private static final Pattern URL = Pattern.compile("(?i)^(https?|rtsp)://\\S+$");
    private static final Pattern FILM = Pattern.compile("^Film (\\d{1,6})$");
    private static final Locale TR = new Locale("tr", "TR");

    static boolean validUrl(String url) { return url.length() <= 4000 && URL.matcher(url).matches(); }

    /** Yeni "Film N" numarası; silinen numaralar yeniden kullanılmaz. */
    static int nextFilm(int stored, List<String> names) {
        int high = stored;
        for (String n : names) {
            Matcher m = FILM.matcher(n);
            if (m.matches()) high = Math.max(high, Integer.parseInt(m.group(1)));
        }
        return high + 1;
    }
    static boolean same(String a, String b) { return a.toLowerCase(TR).equals(b.toLowerCase(TR)); }
    static int find(List<String> categories, String name) {
        for (int i = 0; i < categories.size(); i++) if (same(categories.get(i), name)) return i;
        return -1;
    }
    static boolean move(List<String> categories, int index, int step) {
        int to = index + step;
        if (index < 0 || index >= categories.size() || to < 0 || to >= categories.size()) return false;
        Collections.swap(categories, index, to);
        return true;
    }
    /** Listedeki sıralama anahtarı; kategorisizler en sonda. */
    static int order(List<String> categories, String category) {
        int i = categories.indexOf(category);
        return i < 0 ? Integer.MAX_VALUE : i;
    }
    /** Adresten biçim tahmini; telefonda oynatırken ve etikette kullanılır. */
    static String format(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("rtsp:")) return "RTSP";
        String path = lower.split("[?#]", 2)[0];
        for (String e : new String[]{"m3u8", "mpd", "mp4", "m4v", "webm", "mkv", "mov", "mp3", "m4a", "aac", "ogg", "flac"})
            if (path.endsWith("." + e)) return e.toUpperCase(Locale.ROOT);
        return lower.contains(".m3u8") ? "M3U8" : "LINK";
    }
    /** En fazla max karakter; emoji ortadan bölünmez. */
    static String cut(String s, int max) {
        s = s.trim();
        if (s.length() <= max) return s;
        int end = Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max;
        return s.substring(0, end).trim();
    }
}
