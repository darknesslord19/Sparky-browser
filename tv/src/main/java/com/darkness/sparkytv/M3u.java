package com.darkness.sparkytv;

import java.net.URI;
import java.net.URLDecoder;
import java.util.*;

/** M3U kanal listesi ayrıştırıcısı. Android'e bağlı değildir. */
final class M3u {
    static final int MAX_CHANNELS = 30000;

    static final class Channel {
        String name = "", url = "", group = "", logo = "", referer = "", agent = "";
    }
    /** LIST: içinde kanallar olan liste. STREAM: tek yayının kendi HLS dosyası. OTHER: M3U değil. */
    enum Kind { LIST, STREAM, OTHER }

    static Kind kind(String body) {
        String s = strip(body);
        if (s.contains("#EXT-X-STREAM-INF") || s.contains("#EXT-X-TARGETDURATION") || s.contains("#EXT-X-MEDIA-SEQUENCE")) return Kind.STREAM;
        if (s.contains("#EXTINF")) return Kind.LIST;
        // Başlıksız, yalnızca adreslerden oluşan listeler.
        if (!s.startsWith("<") && s.indexOf('\0') < 0) {
            int links = 0;
            for (String line : s.split("\n")) {
                String l = line.trim();
                if (l.isEmpty() || l.startsWith("#")) continue;
                if (!playable(l.split("\\|", 2)[0]) || l.contains(" ")) return s.startsWith("#EXTM3U") ? Kind.LIST : Kind.OTHER;
                links++;
            }
            if (links > 0) return Kind.LIST;
        }
        return Kind.OTHER;
    }
    private static String strip(String body) {
        return (body.startsWith("﻿") ? body.substring(1) : body).trim();
    }
    static boolean playable(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        return u.startsWith("http://") || u.startsWith("https://") || u.startsWith("rtsp://");
    }

    /** base boşsa (telefondan gelen dosya) yalnızca tam adresler alınır. */
    static List<Channel> parse(String body, String base) {
        List<Channel> out = new ArrayList<>();
        Channel next = new Channel();
        String stickyGroup = "";
        for (String raw : strip(body).split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTINF")) {
                int comma = nameComma(line);
                if (comma >= 0) next.name = line.substring(comma + 1).trim();
                String attrs = comma >= 0 ? line.substring(0, comma) : line;
                next.group = attribute(attrs, "group-title");
                next.logo = attribute(attrs, "tvg-logo");
                if (next.name.isEmpty()) next.name = attribute(attrs, "tvg-name");
                String agent = attribute(attrs, "user-agent");
                if (!agent.isEmpty()) next.agent = agent;
            } else if (line.startsWith("#EXTGRP:")) {
                stickyGroup = line.substring(8).trim();
            } else if (line.startsWith("#EXTVLCOPT:")) {
                String option = line.substring(11).trim();
                int eq = option.indexOf('=');
                if (eq > 0) header(next, option.substring(0, eq).replace("http-", ""), option.substring(eq + 1));
            } else if (!line.startsWith("#")) {
                // Kodi biçimi: adres|User-Agent=...&Referer=...
                int bar = line.indexOf('|');
                String url = bar < 0 ? line : line.substring(0, bar).trim();
                if (bar >= 0) for (String part : line.substring(bar + 1).split("&")) {
                    int eq = part.indexOf('=');
                    if (eq > 0) header(next, part.substring(0, eq), decode(part.substring(eq + 1)));
                }
                if (!url.contains("://") && !base.isEmpty()) {
                    try { url = URI.create(base).resolve(url.replace(" ", "%20")).toString(); }
                    catch (IllegalArgumentException ignored) {}
                }
                if (playable(url)) {
                    next.url = url;
                    if (next.group.isEmpty()) next.group = stickyGroup;
                    if (next.name.isEmpty()) next.name = nameFrom(url);
                    out.add(next);
                    if (out.size() >= MAX_CHANNELS) break;
                }
                next = new Channel();
            }
        }
        return out;
    }
    /** Tırnak dışındaki ilk virgül: kanal adı ondan sonra gelir. */
    private static int nameComma(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) return i;
        }
        // Kapanmamış tırnak varsa son virgül kullanılır.
        return line.lastIndexOf(',');
    }
    private static String attribute(String line, String name) {
        String key = name + "=\"";
        int a = line.toLowerCase(Locale.ROOT).indexOf(key);
        if (a < 0) return "";
        int from = a + key.length(), to = line.indexOf('"', from);
        return to < 0 ? "" : line.substring(from, to).trim();
    }
    private static void header(Channel c, String name, String value) {
        String n = name.trim().toLowerCase(Locale.ROOT);
        if (n.equals("user-agent")) c.agent = value.trim();
        else if (n.equals("referer") || n.equals("referrer")) c.referer = value.trim();
    }
    private static String decode(String s) {
        try { return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"); }
        catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) { return s; }
    }
    static String nameFrom(String url) {
        String path = url.split("[?#]", 2)[0];
        String[] parts = path.substring(path.indexOf("://") + 3).split("/");
        String last = parts.length > 1 ? parts[parts.length - 1] : parts.length > 0 ? parts[0] : "Kanal";
        return decode(last);
    }
}
