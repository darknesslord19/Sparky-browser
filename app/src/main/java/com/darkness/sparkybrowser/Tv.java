package com.darkness.sparkybrowser;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Aynı Wi‑Fi'deki Sparky TV'yi bulur, eşleşir ve istek gönderir. */
final class Tv {
    static final int PORT = 47800;
    private static final Pattern ADDRESS = Pattern.compile("^((\\d{1,3}\\.){3}\\d{1,3})(:(\\d{1,5}))?$");

    static final class Found {
        final String name, host; final int port;
        Found(String name, String host, int port) { this.name = name; this.host = host; this.port = port; }
    }
    /** Kullanıcıya gösterilecek açıklamayı taşır. */
    static final class Problem extends IOException { Problem(String message) { super(message); } }

    private final SharedPreferences prefs;
    private final NsdManager nsd;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean verified;

    // Aşağıdaki arama alanları yalnızca ana iş parçacığında kullanılır.
    private NsdManager.DiscoveryListener discovery;
    private final ArrayDeque<NsdServiceInfo> waiting = new ArrayDeque<>();
    private boolean resolving;
    final Map<String, Found> found = Collections.synchronizedMap(new LinkedHashMap<>());
    private Runnable changed = () -> {};

    Tv(Context c) {
        prefs = c.getSharedPreferences("tv", Context.MODE_PRIVATE);
        nsd = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
    }
    boolean paired() { return prefs.contains("token"); }
    String name() { return prefs.getString("name", "TV"); }
    void forget() { prefs.edit().clear().apply(); verified = false; }
    void recheck() { verified = false; }

    // ---------- Arama ----------
    void search(Runnable onChange) {
        changed = onChange;
        if (discovery != null || nsd == null) return;
        found.clear();
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override public void onServiceFound(NsdServiceInfo s) { main.post(() -> { if (discovery == this) { waiting.add(s); resolveNext(); } }); }
            @Override public void onServiceLost(NsdServiceInfo s) { main.post(() -> { found.remove(s.getServiceName()); changed.run(); }); }
            @Override public void onDiscoveryStarted(String type) {}
            @Override public void onDiscoveryStopped(String type) {}
            @Override public void onStartDiscoveryFailed(String type, int error) { main.post(() -> { if (discovery == this) discovery = null; }); }
            @Override public void onStopDiscoveryFailed(String type, int error) {}
        };
        try { nsd.discoverServices("_sparkytv._tcp", NsdManager.PROTOCOL_DNS_SD, listener); discovery = listener; }
        catch (RuntimeException ignored) {}
    }
    void stopSearch() {
        changed = () -> {};
        if (discovery == null) return;
        try { nsd.stopServiceDiscovery(discovery); } catch (IllegalArgumentException ignored) {}
        discovery = null;
        waiting.clear();
    }
    /** Eski Android sürümleri aynı anda tek çözümleme yapabilir. */
    @SuppressWarnings("deprecation")
    private void resolveNext() {
        if (resolving || waiting.isEmpty()) return;
        resolving = true;
        NsdManager.ResolveListener listener = new NsdManager.ResolveListener() {
            @Override public void onResolveFailed(NsdServiceInfo s, int error) { main.post(() -> { resolving = false; resolveNext(); }); }
            @Override public void onServiceResolved(NsdServiceInfo s) {
                main.post(() -> {
                    resolving = false;
                    InetAddress a = s.getHost();
                    if (a instanceof Inet4Address && local(a)) {
                        found.put(s.getServiceName(), new Found(s.getServiceName(), a.getHostAddress(), s.getPort()));
                        changed.run();
                    }
                    resolveNext();
                });
            }
        };
        try { nsd.resolveService(waiting.poll(), listener); }
        catch (RuntimeException e) { resolving = false; }
    }

    // ---------- İstekler (arka planda çağrılır) ----------
    private static boolean local(InetAddress a) { return a.isSiteLocalAddress() || a.isLinkLocalAddress(); }
    /** "192.168.1.34" veya "192.168.1.34:47801"; yalnızca ev ağı adresleri kabul edilir. */
    static Found manual(String text) {
        java.util.regex.Matcher m = ADDRESS.matcher(text.trim());
        if (!m.matches()) return null;
        for (String part : m.group(1).split("\\.")) if (Integer.parseInt(part) > 255) return null;
        int port = m.group(4) == null ? PORT : Integer.parseInt(m.group(4));
        try { return port > 0 && port < 65536 && local(InetAddress.getByName(m.group(1))) ? new Found("TV", m.group(1), port) : null; }
        catch (UnknownHostException e) { return null; }
    }
    private static String[] http(String host, int port, String method, String path, String body, String token, int timeout) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL("http", host, port, path).openConnection(Proxy.NO_PROXY);
        try {
            h.setConnectTimeout(3500); h.setReadTimeout(timeout); h.setInstanceFollowRedirects(false); h.setUseCaches(false);
            h.setRequestMethod(method);
            if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                h.setDoOutput(true); h.setFixedLengthStreamingMode(b.length);
                try (OutputStream out = h.getOutputStream()) { out.write(b); }
            }
            int status = h.getResponseCode();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = status < 400 ? h.getInputStream() : h.getErrorStream()) {
                byte[] b = new byte[4096]; int n;
                while (in != null && (n = in.read(b)) > 0) { out.write(b, 0, n); if (out.size() > 100000) break; }
            }
            return new String[]{String.valueOf(status), new String(out.toByteArray(), StandardCharsets.UTF_8)};
        } finally { h.disconnect(); }
    }
    void pair(Found tv, String code) throws IOException {
        JSONObject hello;
        try { hello = new JSONObject(http(tv.host, tv.port, "GET", "/hello", null, null, 5000)[1]); }
        catch (IOException | JSONException e) { throw new Problem("TV'ye ulaşılamadı. TV'de Sparky TV açık mı, aynı Wi‑Fi'de misiniz?"); }
        if (!hello.optString("app").equals("sparkytv")) throw new Problem("Bu adreste Sparky TV yok");
        String[] r = http(tv.host, tv.port, "POST", "/pair", code, null, 8000);
        if (r[0].equals("409")) throw new Problem("TV'de eşleştirme ekranını aç (Ayarlar → Telefon eşleştir)");
        if (!r[0].equals("200")) throw new Problem("Kod yanlış. TV'deki güncel kodu yaz.");
        try {
            prefs.edit().putString("token", new JSONObject(r[1]).getString("token")).putString("name", hello.optString("name", "TV"))
                .putString("service", tv.name).putString("host", tv.host).putInt("port", tv.port).apply();
        } catch (JSONException e) { throw new Problem("TV'den geçersiz yanıt"); }
        verified = true;
    }
    private static String proof(String token, String nonce) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            StringBuilder s = new StringBuilder();
            for (byte x : mac.doFinal(nonce.getBytes(StandardCharsets.UTF_8))) s.append(String.format(Locale.ROOT, "%02x", x & 255));
            return s.toString();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    /** Anahtar gönderilmeden önce karşıdaki cihazın eşleştiğimiz TV olduğu doğrulanır. */
    private boolean genuine(String host, int port, String token) {
        byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        StringBuilder nonce = new StringBuilder();
        for (byte x : random) nonce.append(String.format(Locale.ROOT, "%02x", x & 255));
        try {
            JSONArray proofs = new JSONObject(http(host, port, "GET", "/hello?n=" + nonce, null, null, 4000)[1]).getJSONArray("proofs");
            String expected = proof(token, nonce.toString());
            for (int i = 0; i < proofs.length(); i++) if (expected.equals(proofs.optString(i))) return true;
        } catch (IOException | JSONException ignored) {}
        return false;
    }
    /** TV'nin IP adresi değişmişse ağda yeniden arar. */
    private synchronized void verify(String token) throws IOException {
        if (verified) return;
        if (genuine(prefs.getString("host", ""), prefs.getInt("port", PORT), token)) { verified = true; return; }
        main.post(() -> search(changed));
        for (int wait = 0; wait < 10; wait++) {
            try { Thread.sleep(500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            List<Found> all;
            synchronized (found) { all = new ArrayList<>(found.values()); }
            for (Found f : all) if (genuine(f.host, f.port, token)) {
                prefs.edit().putString("host", f.host).putInt("port", f.port).apply();
                verified = true;
                return;
            }
        }
        throw new Problem("TV bulunamadı. TV'de Sparky TV açık olmalı. Olmazsa TV'yi yeniden eşleştir.");
    }
    String request(String path, String body, int timeout) throws IOException {
        String token = prefs.getString("token", null);
        if (token == null) throw new Problem("Önce TV ile eşleş");
        verify(token);
        try {
            String[] r = http(prefs.getString("host", ""), prefs.getInt("port", PORT), "POST", path, body, token, timeout);
            if (r[0].equals("401")) { verified = false; throw new Problem("TV bu telefonu tanımıyor. Yeniden eşleştir."); }
            if (r[0].equals("413")) throw new Problem("Gönderilen dosya çok büyük");
            if (!r[0].equals("200")) throw new Problem("TV isteği kabul etmedi");
            return r[1];
        } catch (Problem e) {
            throw e;
        } catch (IOException e) {
            verified = false;
            throw new Problem("TV ile bağlantı koptu");
        }
    }
}
