package com.darkness.sparkybrowser;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Kayıtlı addan film/dizi adını ve yılını ayırma; arama sonucunu seçme. Android'den bağımsızdır. */
final class Titles {
    static final String NOTICE = "This product uses the TMDB API but is not endorsed or certified by TMDB.";

    static final class Query {
        final String text; final String year;
        Query(String text, String year) { this.text = text; this.year = year; }
    }
    private static final Pattern YEAR = Pattern.compile("[(\\[]\\s*((?:19|20)\\d\\d)\\s*[)\\]]");
    private static final Pattern LAST_YEAR = Pattern.compile("\\s((?:19|20)\\d\\d)$");
    // Küçük harfe çevrilmiş metinde aranır; adın ilk kelimesi hiç kesilmez.
    private static final Pattern JUNK = Pattern.compile("(?<=\\s)(?:izle|seyret|hd|fullhd|full(?=\\s*(?:hd|izle|film|1080|720|$))|4k|1080p|720p|480p"
        + "|türkçe\\s+(?:dublaj|altyazı)\\S*|dublaj|altyazılı|tek\\s+parça|\\d+\\.\\s*(?:sezon|bölüm)|sezon\\s*\\d+)(?![\\p{L}\\p{N}])");

    /** Büyük/küçük harf farkını uzunluğu değiştirmeden kaldırır. */
    private static String lower(String s) { return s.replace('İ', 'i').toLowerCase(Locale.ROOT); }
    private static String trim(String s) { return s.replaceAll("^[\\s\\-–—:,.|]+|[\\s\\-–—:,|]+$", "").replaceAll("\\s+", " "); }

    static Query clean(String raw) {
        String s = raw.replace(" • görüntü", "").replace(" • ses", "").trim(), year = "";
        int bar = s.indexOf('|');
        if (bar > 0) s = s.substring(0, bar).trim();
        if (s.matches("Film \\d+")) return new Query("", "");
        Matcher y = YEAR.matcher(s);
        if (y.find() && !trim(s.substring(0, y.start())).isEmpty()) { year = y.group(1); s = s.substring(0, y.start()); }
        s = trim(s);
        String low = lower(s);
        Matcher junk = JUNK.matcher(low);
        if (low.length() == s.length() && junk.find()) {
            String found = junk.group();
            s = trim(s.substring(0, junk.start()));
            if (found.equals("izle") || found.equals("seyret")) {
                String shorter = s.replaceFirst("(?i)\\s+(?:film|filmi|dizi|dizisi)$", "");
                if (!shorter.isEmpty()) s = trim(shorter);
            }
        }
        Matcher last = LAST_YEAR.matcher(s);
        if (year.isEmpty() && last.find() && Integer.parseInt(last.group(1)) <= 2030) {
            year = last.group(1); s = trim(s.substring(0, last.start()));
        }
        return new Query(s, year);
    }

    private static String key(String s) { return lower(s).replace('ı', 'i').replaceAll("[^\\p{L}\\p{N}]", ""); }

    /**
     * Kendiliğinden seçilecek sonucun sırası; emin olunamazsa -1.
     * Yıl biliniyorsa aynı yıl ve benzer ad, bilinmiyorsa birebir aynı ad aranır.
     */
    static int pick(Query q, String[] titles, String[] originals, String[] years) {
        String wanted = key(q.text);
        if (wanted.isEmpty()) return -1;
        int similar = -1, near = -1;
        for (int i = 0; i < titles.length; i++) {
            String a = key(titles[i]), b = key(originals[i]);
            boolean exact = a.equals(wanted) || b.equals(wanted);
            if (q.year.isEmpty()) { if (exact) return i; continue; }
            if (!years[i].matches("\\d{4}")) continue;
            int gap = Math.abs(Integer.parseInt(years[i]) - Integer.parseInt(q.year));
            if (gap == 0 && exact) return i;
            if (gap == 0 && similar < 0 && (overlaps(a, wanted) || overlaps(b, wanted))) similar = i;
            if (gap == 1 && exact && near < 0) near = i;
        }
        return similar >= 0 ? similar : near;
    }
    private static boolean overlaps(String a, String b) {
        return Math.min(a.length(), b.length()) >= 4 && (a.contains(b) || b.contains(a));
    }
}
