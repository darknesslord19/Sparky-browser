package com.darkness.sparkytv;

import com.darkness.sparkylink.LinesTest;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class Tests {
    static int count;
    static void check(boolean ok, String what) { count++; if (!ok) throw new AssertionError(what); }

    static String[] request(int port, String method, String path, String body, String... headers) throws IOException {
        try (Socket s = new Socket("127.0.0.1", port)) {
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            StringBuilder h = new StringBuilder(method + " " + path + " HTTP/1.1\r\nContent-Length: " + b.length + "\r\n");
            for (String x : headers) h.append(x).append("\r\n");
            s.getOutputStream().write((h + "\r\n").getBytes(StandardCharsets.UTF_8));
            s.getOutputStream().write(b);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            try { while ((n = s.getInputStream().read(buf)) > 0) out.write(buf, 0, n); } catch (SocketException ignored) {}
            String r = new String(out.toByteArray(), StandardCharsets.UTF_8);
            if (r.isEmpty()) return new String[]{"closed", ""};
            return new String[]{r.split(" ")[1], r.substring(r.indexOf("\r\n\r\n") + 4)};
        }
    }

    public static void main(String[] args) throws Exception {
        // Kategorili liste
        String list = "﻿#EXTM3U\r\n#EXTINF:-1 tvg-logo=\"http://a/l.png\" group-title=\"Haber, Gündem\",Kanal, Bir\r\nhttp://x.test/1.m3u8\r\n"
            + "#EXTINF:-1,İki\r\n#EXTGRP:Spor\r\n#EXTVLCOPT:http-user-agent=Ajan/1\r\n#EXTVLCOPT:http-referrer=http://r.test/\r\nsub/2.ts\r\n"
            + "#EXTINF:-1 group-title=\"Film\",Üç\r\nhttps://x.test/3.mp4|User-Agent=A%20B&Referer=http://z.test/\r\n"
            + "#EXTINF:-1,Dosya\r\nfile:///etc/passwd\r\nrtsp://cam.test/live\r\n";
        check(M3u.kind(list) == M3u.Kind.LIST, "liste türü");
        List<M3u.Channel> c = M3u.parse(list, "http://host.test/dir/list.m3u");
        check(c.size() == 4, "kanal sayısı " + c.size());
        check(c.get(0).name.equals("Kanal, Bir") && c.get(0).group.equals("Haber, Gündem") && c.get(0).logo.equals("http://a/l.png"), "öznitelikler");
        check(c.get(1).url.equals("http://host.test/dir/sub/2.ts") && c.get(1).group.equals("Spor") && c.get(1).agent.equals("Ajan/1") && c.get(1).referer.equals("http://r.test/"), "göreli adres ve VLC seçenekleri");
        check(c.get(2).url.equals("https://x.test/3.mp4") && c.get(2).agent.equals("A B") && c.get(2).referer.equals("http://z.test/"), "Kodi başlıkları");
        check(c.get(3).url.startsWith("rtsp://") && c.get(3).name.equals("live"), "rtsp ve addan türetme");
        check(M3u.parse("sub/2.ts\n", "").isEmpty(), "dosyadaki göreli adres atlanır");
        // Tek yayın
        check(M3u.kind("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow.m3u8\n") == M3u.Kind.STREAM, "ana HLS");
        check(M3u.kind("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\na.ts\n") == M3u.Kind.STREAM, "medya HLS");
        check(M3u.kind("<!DOCTYPE html><html></html>") == M3u.Kind.OTHER, "html");
        check(M3u.kind("http://a.test/1\nhttp://a.test/2\n") == M3u.Kind.LIST, "başlıksız liste");

        // Sunucu ve eşleştirme
        Set<String> tokens = Collections.synchronizedSet(new LinkedHashSet<>());
        Server server = new Server(new Server.App() {
            public String name() { return "Salon \"TV\""; }
            public Set<String> tokens() { synchronized (tokens) { return new LinkedHashSet<>(tokens); } }
            public void addToken(String t) { tokens.add(t); }
            public void paired() {}
            public String handle(String path, String body) { return "{\"got\":\"" + path + body + "\"}"; }
        });
        int port = server.start();
        check(request(port, "POST", "/pair", "123456")[0].equals("409"), "ekran kapalıyken eşleşme yok");
        check(request(port, "POST", "/add", "x")[0].equals("401"), "yetkisiz");
        String code = server.openPairing();
        String wrong = code.equals("000000") ? "111111" : "000000";
        check(request(port, "POST", "/pair", code, "Origin: http://kotu.test")[0].equals("403") && tokens.isEmpty(), "web isteği reddi");
        for (int i = 0; i < 5; i++) check(request(port, "POST", "/pair", wrong)[0].equals("403"), "yanlış kod");
        check(!server.code().equals(code), "kod yenilendi");
        String[] ok = request(port, "POST", "/pair", server.code());
        check(ok[0].equals("200") && tokens.size() == 1, "eşleşme");
        String token = ok[1].split("\"")[3];
        check(server.code() == null, "kod tek kullanımlık");
        check(request(port, "POST", "/add", "veri", "Authorization: Bearer " + token)[1].contains("/addveri"), "yetkili istek");
        check(request(port, "POST", "/add", "veri", "Authorization: Bearer " + token + "0")[0].equals("401"), "yanlış anahtar");
        String nonce = "00112233445566778899aabb";
        check(request(port, "GET", "/hello?n=" + nonce, "")[1].contains(Server.proof(token, nonce)), "TV doğrulaması");
        check(request(port, "GET", "/hello?n=" + nonce, "")[1].contains("Salon TV"), "ad temizleme");
        server.stop();
        LinesTest.run();
        System.out.println("Tamam: " + count + " TV kontrolü");
    }
}
