package com.darkness.sparkybrowser;

import java.io.*;
import java.net.URL;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bir M3U8 adresinin ana liste mi, sessiz video mu, yalnızca ses mi olduğunu belirler. Android'e bağlı değildir. */
final class StreamInfo {
    /** Sıra, listedeki öncelik sırasıdır. */
    enum Kind { MASTER, BOTH, UNKNOWN, VIDEO, AUDIO }

    Kind kind = Kind.UNKNOWN;
    /** Ana listedeki kaliteler, büyükten küçüğe. */
    final TreeSet<Integer> heights = new TreeSet<>(Collections.reverseOrder());
    /** Ana listenin işaret ettiği adresler hakkında kesin bilgiler. */
    final Map<String, Kind> children = new HashMap<>();
    final Map<String, Integer> childHeights = new HashMap<>();
    int seconds;
    boolean live, encrypted;

    private static final Pattern ATTRIBUTE = Pattern.compile("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)");
    private static Map<String, String> attributes(String line) {
        Map<String, String> out = new HashMap<>();
        Matcher m = ATTRIBUTE.matcher(line.substring(line.indexOf(':') + 1));
        while (m.find()) out.put(m.group(1), m.group(2).replace("\"", ""));
        return out;
    }
    private static String resolve(String base, String relative) throws IOException { return new URL(new URL(base), relative).toString(); }

    static StreamInfo analyze(String url, Hls.Headers headers) throws IOException {
        String body = Hls.text(url, headers);
        if (!body.trim().startsWith("#EXTM3U")) throw new IOException("M3U8 değil");
        if (!body.contains("#EXT-X-STREAM-INF")) {
            StreamInfo s = new StreamInfo();
            s.media(url, body, headers, true);
            return s;
        }
        StreamInfo s = master(url, body);
        // Süre ve canlılık için ilk kaliteye bakılır; kısa reklam videoları böyle ayırt edilir.
        for (Map.Entry<String, Integer> e : s.childHeights.entrySet()) {
            try {
                StreamInfo child = new StreamInfo();
                child.media(e.getKey(), Hls.text(e.getKey(), headers), headers, false);
                s.seconds = child.seconds; s.live = child.live; s.encrypted = child.encrypted;
            } catch (IOException ignored) {}
            break;
        }
        return s;
    }
    static StreamInfo master(String url, String body) throws IOException {
        StreamInfo s = new StreamInfo();
        s.kind = Kind.MASTER;
        String[] lines = body.split("\\r?\\n");
        // Ses grubu → sesi ayrı adresten mi geliyor? (URI'siz seçenek varsa ses videonun içindedir.)
        Map<String, Boolean> separate = new HashMap<>();
        for (String line : lines) {
            if (!line.startsWith("#EXT-X-MEDIA:")) continue;
            Map<String, String> a = attributes(line);
            if (!"AUDIO".equals(a.get("TYPE"))) continue;
            boolean own = a.containsKey("URI");
            if (own) s.children.put(resolve(url, a.get("URI")), Kind.AUDIO);
            separate.merge(String.valueOf(a.get("GROUP-ID")), own, (x, y) -> x && y);
        }
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("#EXT-X-STREAM-INF:")) continue;
            Map<String, String> a = attributes(lines[i]);
            int j = i + 1;
            while (j < lines.length && (lines[j].trim().isEmpty() || lines[j].startsWith("#"))) j++;
            if (j >= lines.length) break;
            String child = resolve(url, lines[j].trim());
            int height = 0;
            Matcher r = Pattern.compile("\\d+x(\\d+)").matcher(String.valueOf(a.get("RESOLUTION")));
            if (r.matches()) height = Integer.parseInt(r.group(1));
            if (height > 0) s.heights.add(height);
            String codecs = a.containsKey("CODECS") ? a.get("CODECS").toLowerCase(Locale.ROOT) : "";
            boolean picture = codecs.matches(".*(avc|hvc|hev|vp0?[89]|av01|dvh).*"), sound = codecs.matches(".*(mp4a|ac-3|ec-3|opus|flac|mp3).*");
            s.childHeights.put(child, height);
            if (s.children.get(child) == Kind.AUDIO) continue;
            if (sound && !picture && height == 0) s.children.put(child, Kind.AUDIO);
            else if (Boolean.TRUE.equals(separate.get(a.get("AUDIO")))) s.children.put(child, Kind.VIDEO);
            else if (picture && sound) s.children.put(child, Kind.BOTH);
            else if (picture) s.children.put(child, Kind.VIDEO);
            // Bilgi yoksa karar parçanın içine bakılarak verilir.
        }
        return s;
    }
    private void media(String url, String body, Hls.Headers headers, boolean inspect) throws IOException {
        double total = 0; String first = null, init = null;
        for (String raw : body.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.startsWith("#EXTINF:")) {
                try { total += Double.parseDouble(line.substring(8).split(",")[0]); } catch (NumberFormatException ignored) {}
            } else if (line.startsWith("#EXT-X-KEY") && !line.contains("METHOD=NONE")) encrypted = true;
            else if (line.startsWith("#EXT-X-MAP:")) {
                String u = attributes(line).get("URI");
                if (u != null && init == null) init = resolve(url, u);
            } else if (!line.isEmpty() && !line.startsWith("#") && first == null) first = resolve(url, line);
        }
        seconds = (int) Math.round(total);
        live = !body.contains("#EXT-X-ENDLIST");
        // Şifreli parçanın içeriği okunmaz.
        if (!inspect || encrypted || first == null) return;
        try { kind = sniffBytes(head(init != null ? init : first, headers)); }
        catch (IOException ignored) {}
    }
    private static byte[] head(String url, Hls.Headers headers) throws IOException {
        try (InputStream in = Hls.connect(url, headers)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while (out.size() < 512 * 1024 && (n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toByteArray();
        }
    }
    private static Kind of(boolean video, boolean audio) {
        return video && audio ? Kind.BOTH : video ? Kind.VIDEO : audio ? Kind.AUDIO : Kind.UNKNOWN;
    }
    /** MPEG-TS, MP4 başlangıç bölümü veya ham ses. */
    static Kind sniffBytes(byte[] d) {
        if (d.length < 8) return Kind.UNKNOWN;
        if ((d[0] == 'I' && d[1] == 'D' && d[2] == '3') || ((d[0] & 0xFF) == 0xFF && (d[1] & 0xF6) == 0xF0)) return Kind.AUDIO;
        for (int start = 0; start < 188 && start + 376 < d.length; start++)
            if (d[start] == 0x47 && d[start + 188] == 0x47 && d[start + 376] == 0x47) return transport(d, start);
        boolean video = false, audio = false;
        for (int i = 0; i + 16 <= d.length; i++) {
            if (d[i] != 'h' || d[i + 1] != 'd' || d[i + 2] != 'l' || d[i + 3] != 'r') continue;
            String type = new String(d, i + 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
            video |= type.equals("vide"); audio |= type.equals("soun");
        }
        return of(video, audio);
    }
    private static Kind transport(byte[] d, int start) {
        Set<Integer> tables = new HashSet<>();
        for (int p = start; p + 188 <= d.length && d[p] == 0x47; p += 188) {
            int pid = ((d[p + 1] & 0x1F) << 8) | (d[p + 2] & 0xFF);
            if ((d[p + 1] & 0x40) == 0 || (pid != 0 && !tables.contains(pid))) continue;
            int control = (d[p + 3] >> 4) & 3, at = p + 4, end = p + 188;
            if (control == 2) continue;
            if (control == 3) at += 1 + (d[at] & 0xFF);
            if (at >= end) continue;
            at += 1 + (d[at] & 0xFF);
            if (at + 12 > end) continue;
            int stop = Math.min(end, at + 3 + (((d[at + 1] & 0x0F) << 8) | (d[at + 2] & 0xFF)) - 4);
            if (pid == 0) {
                for (int e = at + 8; e + 4 <= stop; e += 4)
                    if (((d[e] & 0xFF) << 8 | (d[e + 1] & 0xFF)) != 0) tables.add(((d[e + 2] & 0x1F) << 8) | (d[e + 3] & 0xFF));
            } else if (d[at] == 0x02) {
                boolean video = false, audio = false;
                for (int e = at + 12 + (((d[at + 10] & 0x0F) << 8) | (d[at + 11] & 0xFF)); e + 5 <= stop;
                     e += 5 + (((d[e + 3] & 0x0F) << 8) | (d[e + 4] & 0xFF))) {
                    int type = d[e] & 0xFF;
                    video |= type == 0x01 || type == 0x02 || type == 0x10 || type == 0x1B || type == 0x24;
                    audio |= type == 0x03 || type == 0x04 || type == 0x0F || type == 0x11 || type == 0x81 || type == 0x87;
                }
                return of(video, audio);
            }
        }
        return Kind.UNKNOWN;
    }
}
