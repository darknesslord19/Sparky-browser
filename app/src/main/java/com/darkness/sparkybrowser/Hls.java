package com.darkness.sparkybrowser;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Basit HLS indirici: yalnızca şifresiz ve bitmiş (canlı olmayan) yayınlar. Android'e bağımlı değildir. */
final class Hls {
    interface Headers { Map<String, String> forUrl(String url); }
    static final class Plan { final List<String> parts = new ArrayList<>(); boolean mp4; }

    private static InputStream connect(String url, Headers headers) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            URL u = new URL(url);
            if (!u.getProtocol().equals("http") && !u.getProtocol().equals("https")) throw new IOException("Desteklenmeyen adres");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(20000); c.setReadTimeout(30000);
            // Yönlendirmeyi elle izle: çerezler her adres için yeniden seçilsin.
            c.setInstanceFollowRedirects(false);
            for (Map.Entry<String, String> h : headers.forUrl(url).entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String next = c.getHeaderField("Location");
                c.disconnect();
                if (next == null) throw new IOException("Hatalı yönlendirme");
                url = new URL(u, next).toString();
                continue;
            }
            if (code != 200) throw new IOException("Sunucu hatası " + code);
            return c.getInputStream();
        }
        throw new IOException("Çok fazla yönlendirme");
    }
    private static String text(String url, Headers headers) throws IOException {
        try (InputStream in = connect(url, headers)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n);
                if (out.size() > 4_000_000) throw new IOException("Liste çok büyük");
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
    private static String resolve(String base, String relative) throws IOException {
        return new URL(new URL(base), relative).toString();
    }
    static Plan plan(String url, Headers headers) throws IOException {
        String body = text(url, headers);
        if (!body.trim().startsWith("#EXTM3U")) throw new IOException("Geçerli bir M3U8 değil");
        if (body.contains("#EXT-X-STREAM-INF")) {
            if (Pattern.compile("#EXT-X-MEDIA:(?=[^\\n]*TYPE=AUDIO)(?=[^\\n]*URI=)").matcher(body).find())
                throw new IOException("Sesi ayrı gelen yayınlar henüz indirilemiyor");
            String[] lines = body.split("\\r?\\n");
            long best = -1; String chosen = null;
            for (int i = 0; i < lines.length; i++) {
                if (!lines[i].startsWith("#EXT-X-STREAM-INF")) continue;
                Matcher m = Pattern.compile("[:,]BANDWIDTH=(\\d+)").matcher(lines[i]);
                long rate = m.find() ? Long.parseLong(m.group(1)) : 0;
                int j = i + 1;
                while (j < lines.length && (lines[j].trim().isEmpty() || lines[j].startsWith("#"))) j++;
                if (j < lines.length && rate > best) { best = rate; chosen = lines[j].trim(); }
            }
            if (chosen == null) throw new IOException("Kalite listesi boş");
            url = resolve(url, chosen);
            body = text(url, headers);
        }
        for (String line : body.split("\\r?\\n"))
            if (line.startsWith("#EXT-X-KEY") && !line.contains("METHOD=NONE")) throw new IOException("Şifreli yayınlar indirilemez");
        if (body.contains("#EXT-X-BYTERANGE")) throw new IOException("Bu yayın biçimi henüz desteklenmiyor");
        if (!body.contains("#EXT-X-ENDLIST")) throw new IOException("Canlı yayın indirilemiyor");
        Plan plan = new Plan();
        int maps = 0;
        for (String raw : body.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.startsWith("#EXT-X-MAP")) {
                Matcher m = Pattern.compile("URI=\"([^\"]+)\"").matcher(line);
                if (++maps > 1 || line.contains("BYTERANGE") || !m.find()) throw new IOException("Bu yayın biçimi henüz desteklenmiyor");
                plan.parts.add(resolve(url, m.group(1))); plan.mp4 = true;
            } else if (!line.isEmpty() && !line.startsWith("#")) plan.parts.add(resolve(url, line));
        }
        if (plan.parts.isEmpty()) throw new IOException("İndirilecek parça yok");
        return plan;
    }
    interface Progress { void at(int done, int total); }
    static long save(Plan plan, Headers headers, OutputStream out, Progress progress) throws IOException {
        long total = 0; byte[] b = new byte[65536];
        for (int i = 0; i < plan.parts.size(); i++) {
            try (InputStream in = connect(plan.parts.get(i), headers)) {
                int n;
                while ((n = in.read(b)) > 0) { out.write(b, 0, n); total += n; }
            }
            progress.at(i + 1, plan.parts.size());
        }
        return total;
    }
}
