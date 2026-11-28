package com.darkness.sparkytv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Telefonun bağlandığı küçük HTTP sunucusu ve eşleştirme kuralları. Android'e bağlı değildir. */
final class Server {
    static final int FIRST_PORT = 47800;
    private static final int MAX_BODY = 6 * 1024 * 1024, MAX_TRIES = 5;

    interface App {
        String name();
        Set<String> tokens();
        void addToken(String token);
        /** Eşleştirme tamamlandı. */
        void paired();
        /** Yetkili istek; dönen metin JSON olmalıdır. */
        String handle(String path, String body) throws Exception;
    }

    private final App app;
    private final SecureRandom random = new SecureRandom();
    private ServerSocket socket;
    private ThreadPoolExecutor workers;
    private String code;
    private int tries;

    Server(App app) { this.app = app; }

    synchronized int start() throws IOException {
        if (socket != null) return socket.getLocalPort();
        IOException last = null;
        for (int p = FIRST_PORT; p < FIRST_PORT + 10 && socket == null; p++) {
            ServerSocket s = new ServerSocket();
            try { s.setReuseAddress(true); s.bind(new InetSocketAddress(p)); socket = s; }
            catch (IOException e) { last = e; s.close(); }
        }
        if (socket == null) throw last;
        workers = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
        ServerSocket mine = socket;
        ThreadPoolExecutor pool = workers;
        new Thread(() -> {
            while (!mine.isClosed()) {
                try {
                    Socket client = mine.accept();
                    try { pool.execute(() -> serve(client)); }
                    catch (RejectedExecutionException e) { client.close(); }
                } catch (IOException ignored) {}
            }
        }, "sunucu").start();
        return socket.getLocalPort();
    }
    synchronized void stop() {
        if (socket == null) return;
        try { socket.close(); } catch (IOException ignored) {}
        workers.shutdown();
        socket = null;
    }

    /** Eşleştirme ekranı açıkken geçerli bir kod vardır; kapanınca kimse eşleşemez. */
    synchronized String openPairing() {
        code = String.format(Locale.ROOT, "%06d", random.nextInt(1000000));
        tries = 0;
        return code;
    }
    synchronized void closePairing() { code = null; }
    synchronized String code() { return code; }

    private synchronized String tryPair(String entered) {
        if (code == null) return null;
        if (!MessageDigest.isEqual(code.getBytes(StandardCharsets.UTF_8), entered.getBytes(StandardCharsets.UTF_8))) {
            // Deneme yanılmaya karşı: birkaç yanlıştan sonra kod değişir.
            if (++tries >= MAX_TRIES) openPairing();
            return null;
        }
        byte[] b = new byte[32];
        random.nextBytes(b);
        String token = hex(b);
        app.addToken(token);
        code = null;
        return token;
    }
    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x & 255));
        return s.toString();
    }
    static String proof(String token, String nonce) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return hex(mac.doFinal(nonce.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0 && c != '\n') {
            if (out.size() > 4096) throw new IOException("satır çok uzun");
            if (c != '\r') out.write(c);
        }
        return new String(out.toByteArray(), StandardCharsets.ISO_8859_1);
    }
    private void serve(Socket client) {
        try (Socket s = client) {
            s.setSoTimeout(15000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            String[] first = readLine(in).split(" ");
            if (first.length < 2) return;
            Map<String, String> headers = new HashMap<>();
            for (int i = 0; ; i++) {
                String line = readLine(in);
                if (line.isEmpty()) break;
                if (i > 60) return;
                int colon = line.indexOf(':');
                if (colon > 0) headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
            }
            // Web sayfalarından gelen istekler (Origin taşır) kabul edilmez.
            if (headers.containsKey("origin")) { reply(s, 403, "{}"); return; }
            String path = first[1];
            if (first[0].equals("GET") && path.startsWith("/hello")) {
                // Telefon, gizli anahtarını göndermeden önce karşıdakinin eşleştiği TV olduğunu doğrular.
                String nonce = path.contains("?n=") ? path.substring(path.indexOf("?n=") + 3) : "";
                StringBuilder proofs = new StringBuilder();
                if (nonce.matches("[0-9a-f]{16,64}")) for (String t : app.tokens()) proofs.append(proofs.length() > 0 ? "," : "").append('"').append(proof(t, nonce)).append('"');
                reply(s, 200, "{\"app\":\"sparkytv\",\"name\":\"" + app.name().replaceAll("[\"\\\\\\p{Cntrl}]", "") + "\",\"proofs\":[" + proofs + "]}");
                return;
            }
            if (!first[0].equals("POST")) { reply(s, 404, "{}"); return; }
            String auth = headers.get("authorization");
            boolean known = false;
            if (auth != null && auth.startsWith("Bearer "))
                for (String t : app.tokens()) known |= MessageDigest.isEqual(t.getBytes(StandardCharsets.UTF_8), auth.substring(7).getBytes(StandardCharsets.UTF_8));
            if (!path.equals("/pair") && !known) { reply(s, 401, "{}"); return; }
            int length;
            try { length = Integer.parseInt(headers.getOrDefault("content-length", "0")); }
            catch (NumberFormatException e) { reply(s, 400, "{}"); return; }
            if (length < 0 || length > (path.equals("/pair") ? 64 : MAX_BODY)) { reply(s, 413, "{}"); return; }
            byte[] body = new byte[length];
            new DataInputStream(in).readFully(body);
            String text = new String(body, StandardCharsets.UTF_8);
            if (path.equals("/pair")) {
                if (code() == null) { reply(s, 409, "{}"); return; }
                String token = tryPair(text.trim());
                if (token == null) {
                    try { Thread.sleep(700); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    reply(s, 403, "{}");
                } else { reply(s, 200, "{\"token\":\"" + token + "\"}"); app.paired(); }
                return;
            }
            try { reply(s, 200, app.handle(path, text)); }
            catch (Exception e) { reply(s, 400, "{}"); }
        } catch (IOException ignored) {}
    }
    private static void reply(Socket s, int status, String json) throws IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        OutputStream out = s.getOutputStream();
        out.write(("HTTP/1.1 " + status + " OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: " + b.length
            + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(b);
        out.flush();
    }
}
