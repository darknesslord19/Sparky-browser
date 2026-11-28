package com.darkness.sparkylink;

import java.net.URLDecoder;
import java.util.*;
import java.util.regex.*;

/** Defter metnini linklere ayırır: her satıra bir link, istenirse "Ad | link". */
final class Lines {
    static final class Link {
        final String name, url;
        Link(String name, String url) { this.name = name; this.url = url; }
    }
    private static final Pattern URL = Pattern.compile("(?i)(https?|rtsp)://\\S+");

    static List<Link> parse(String text) {
        List<Link> out = new ArrayList<>();
        String pending = "";
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            Matcher m = URL.matcher(line);
            if (!m.find()) {
                // Linkin üstündeki satır adı olabilir.
                pending = line;
                continue;
            }
            String name = line.substring(0, m.start()).replaceAll("[\\s|:=\\-–]+$", "").trim();
            if (name.isEmpty()) name = pending;
            out.add(new Link(name.length() > 80 ? name.substring(0, 80) : name, m.group()));
            pending = "";
        }
        return out;
    }
    /** "base 3" biçimindeki adlardaki en büyük sayı. */
    static int highest(String base, Collection<String> names) {
        Pattern p = Pattern.compile(Pattern.quote(base) + " (\\d{1,6})");
        int max = 0;
        for (String n : names) {
            Matcher m = p.matcher(n);
            if (m.matches()) max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        return max;
    }
    /**
     * Her linke ad verir: satırdaki ad, yoksa yazılan ad, o da yoksa "Film N".
     * Aynı yazılan ad birden çok linke düşerse numaralanır. last: şimdiye kadar verilen en büyük Film numarası.
     */
    static List<String> assign(List<Link> links, String typed, Collection<String> existing, int last) {
        int unnamed = 0;
        for (Link l : links) if (l.name.isEmpty()) unnamed++;
        String base = typed.isEmpty() ? "Film" : typed;
        int number = highest(base, existing);
        if (typed.isEmpty()) number = Math.max(number, last);
        for (Link l : links) number = Math.max(number, highest(base, Collections.singletonList(l.name)));
        List<String> out = new ArrayList<>();
        for (Link l : links) {
            if (!l.name.isEmpty()) out.add(l.name);
            else if (!typed.isEmpty() && unnamed == 1) out.add(typed);
            else out.add(base + " " + ++number);
        }
        return out;
    }
    static String nameFrom(String url) {
        String path = url.split("[?#]", 2)[0];
        String[] parts = path.substring(path.indexOf("://") + 3).split("/");
        String last = parts[parts.length > 1 ? parts.length - 1 : 0];
        try { return URLDecoder.decode(last.replace("+", "%2B"), "UTF-8"); }
        catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) { return last; }
    }
    /** Yalnızca ekranda gösterilen tahmin; kesin türü TV dosyayı okuyunca belirler. */
    static String tag(String url) {
        String u = url.toLowerCase(Locale.ROOT), path = u.split("[?#]", 2)[0];
        if (path.endsWith(".m3u8")) return "M3U8";
        if (path.endsWith(".m3u") || u.contains("type=m3u")) return "M3U";
        for (String e : new String[]{".mp4", ".mkv", ".webm", ".ts", ".mpd", ".mp3", ".aac"})
            if (path.endsWith(e)) return e.substring(1).toUpperCase(Locale.ROOT);
        return "LİNK";
    }
}
