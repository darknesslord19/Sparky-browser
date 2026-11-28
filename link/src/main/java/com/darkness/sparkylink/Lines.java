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
            if (name.isEmpty()) name = nameFrom(m.group());
            out.add(new Link(name.length() > 80 ? name.substring(0, 80) : name, m.group()));
            pending = "";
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
