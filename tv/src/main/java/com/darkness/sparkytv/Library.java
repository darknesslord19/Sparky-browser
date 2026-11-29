package com.darkness.sparkytv;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Telefondan gelen kaynaklar (tek link veya kategorili liste), kanallar, favoriler ve ayarlar.
 * Ağ ve dosya işleri arka planda çağrılmalıdır.
 */
final class Library {
    static final class Item {
        String name, url, group, logo, referer, agent, source;
        boolean hls;
        /** Telefondan gelen TMDB bilgisi; yoksa boş. */
        String poster = "", backdrop = "", year = "", score = "", kind = "", overview = "";
    }
    private static final int MAX_LIST = 8 * 1024 * 1024;
    static final String DEFAULT_GROUP = "Notlarım";

    static final OkHttpClient HTTP = new OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build();

    private final SharedPreferences prefs;
    private final File dir;
    /** Değiştirilmez; her yüklemede yenisiyle değiştirilir. */
    private volatile List<Item> items = Collections.emptyList();

    Library(Context c) {
        prefs = c.getSharedPreferences("sparkytv", Context.MODE_PRIVATE);
        dir = c.getFilesDir();
    }
    List<Item> items() { return items; }

    // ---------- Ayarlar ----------
    String text(String key, String fallback) { return prefs.getString(key, fallback); }
    void setText(String key, String value) { prefs.edit().putString(key, value).apply(); }
    int number(String key) { return prefs.getInt(key, 0); }
    void setNumber(String key, int value) { prefs.edit().putInt(key, value).apply(); }

    synchronized Set<String> tokens() { return new LinkedHashSet<>(strings("tokens")); }
    synchronized void addToken(String t) {
        List<String> all = strings("tokens");
        all.add(t);
        while (all.size() > 8) all.remove(0);
        save("tokens", all);
    }
    synchronized void forgetPhones() { prefs.edit().remove("tokens").apply(); }

    private List<String> strings(String key) {
        List<String> out = new ArrayList<>();
        JSONArray a = array(key);
        for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        return out;
    }
    private void save(String key, List<String> values) { prefs.edit().putString(key, new JSONArray(values).toString()).apply(); }
    private JSONArray array(String key) {
        try { return new JSONArray(prefs.getString(key, "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    // ---------- Favoriler ve geçmiş ----------
    synchronized boolean favorite(Item i) { return strings("favorites").contains(i.url); }
    synchronized Set<String> favorites() { return new HashSet<>(strings("favorites")); }
    synchronized boolean toggleFavorite(Item i) {
        List<String> all = strings("favorites");
        boolean add = !all.remove(i.url);
        if (add) all.add(i.url);
        save("favorites", all);
        return add;
    }
    synchronized List<String> recents() { return strings("recents"); }
    synchronized void watched(Item i) {
        List<String> all = strings("recents");
        all.remove(i.url);
        all.add(0, i.url);
        while (all.size() > 30) all.remove(all.size() - 1);
        save("recents", all);
    }

    // ---------- Kaldığı yer ----------
    synchronized long resumePosition(String url) { return Resume.find(strings("resume"), url); }
    synchronized void forgetPosition(String url) {
        List<String> all = strings("resume"), left = Resume.remove(all, url);
        if (left.size() != all.size()) save("resume", left);
    }
    synchronized void rememberPosition(String url, long position, long duration) {
        Resume.Action action = Resume.decide(position, duration);
        if (action == Resume.Action.SAVE) save("resume", Resume.put(strings("resume"), url, position, duration));
        else if (action == Resume.Action.FORGET) forgetPosition(url);
    }

    // ---------- Kaynaklar ----------
    synchronized List<JSONObject> sources() {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = array("sources");
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        return out;
    }
    private void saveSources(List<JSONObject> all) { prefs.edit().putString("sources", new JSONArray(all).toString()).apply(); }
    private File cache(String id) { return new File(dir, "src_" + id + ".m3u"); }

    synchronized void remove(String id) {
        List<JSONObject> all = sources();
        all.removeIf(s -> s.optString("id").equals(id));
        saveSources(all);
        cache(id).delete();
        load();
    }

    private static String clean(JSONObject o, String key, int max) {
        String s = o.optString(key, "").replaceAll("[\\r\\n\\u0000]", " ").trim();
        return s.length() > max ? s.substring(0, max) : s;
    }
    /** Telefondan gelen tek kaynağı ekler veya günceller. Dönen nesne telefona sonuç olarak gider. */
    JSONObject add(JSONObject in) throws JSONException {
        String id = clean(in, "id", 40), url = clean(in, "url", 4000), content = in.optString("content", "");
        if (!id.matches("[a-zA-Z0-9_-]{1,40}")) throw new JSONException("id");
        JSONObject source = new JSONObject().put("id", id).put("url", url)
            .put("type", clean(in, "type", 10)).put("category", clean(in, "category", 40))
            .put("referer", clean(in, "referer", 2000)).put("agent", clean(in, "agent", 500));
        String name = clean(in, "name", 80);
        source.put("name", name.isEmpty() ? "Kanal" : name);
        JSONObject art = in.optJSONObject("art");
        if (art != null) source.put("art", new JSONObject().put("poster", Art.image(art.optString("poster")))
            .put("backdrop", Art.image(art.optString("backdrop"))).put("year", Art.year(art.optString("year")))
            .put("score", Art.score(art.optString("score"))).put("kind", Art.kind(art.optString("kind")))
            .put("overview", Art.overview(art.optString("overview"))));
        JSONObject result = new JSONObject().put("id", id);
        String error = content.isEmpty() && !M3u.playable(url) ? "Geçersiz link" : resolve(source, content);
        if (error != null) return result.put("ok", false).put("error", error);
        synchronized (this) {
            List<JSONObject> all = sources();
            for (JSONObject s : all)
                if (!s.optString("id").equals(id) && !url.isEmpty() && s.optString("url").equals(url)) cache(s.optString("id")).delete();
            all.removeIf(s -> s.optString("id").equals(id) || !url.isEmpty() && s.optString("url").equals(url));
            all.add(source);
            saveSources(all);
        }
        return result.put("ok", true).put("list", source.optString("kind").equals("list")).put("channels", source.optInt("count"));
    }

    /** Kaynağın tek yayın mı kanal listesi mi olduğunu belirler. Hata varsa açıklaması döner. */
    private String resolve(JSONObject source, String content) throws JSONException {
        String url = source.optString("url"), type = source.optString("type");
        if (!content.isEmpty()) {
            if (M3u.kind(content) != M3u.Kind.LIST) return "Dosyada kanal listesi bulunamadı";
            return keepList(source, content, "");
        }
        String path = url.toLowerCase(Locale.ROOT).split("[?#]", 2)[0];
        boolean media = url.toLowerCase(Locale.ROOT).startsWith("rtsp:") || path.matches(".*\\.(mp4|mkv|webm|mov|ts|mpd|mp3|m4a|aac|flac|ogg)$");
        if (type.equals("single") || media && !type.equals("list")) return keepSingle(source, path.endsWith(".m3u8"));
        Request.Builder request;
        try { request = new Request.Builder().url(url); }
        catch (IllegalArgumentException e) { return "Geçersiz link"; }
        try {
            if (!source.optString("referer").isEmpty()) request.header("Referer", source.optString("referer"));
            if (!source.optString("agent").isEmpty()) request.header("User-Agent", source.optString("agent"));
        } catch (IllegalArgumentException e) { return "Referer veya User-Agent geçersiz"; }
        okhttp3.Call call = HTTP.newCall(request.build());
        call.timeout().timeout(40, TimeUnit.SECONDS);
        try (Response response = call.execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("Sunucu " + response.code());
            InputStream in = response.body().byteStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            boolean checked = type.equals("list");
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n);
                if (!checked && out.size() >= 16) {
                    checked = true;
                    // Sonu gelmeyen canlı yayınlar baştan anlaşılır; tamamı indirilmez.
                    String start = new String(out.toByteArray(), StandardCharsets.UTF_8).replace("﻿", "").trim();
                    if (!start.startsWith("#EXT") && !start.startsWith("http")) return keepSingle(source, path.endsWith(".m3u8"));
                }
                if (out.size() > MAX_LIST) return "Liste çok büyük (en fazla 8 MB)";
            }
            String body = new String(out.toByteArray(), StandardCharsets.UTF_8);
            M3u.Kind kind = M3u.kind(body);
            if (kind == M3u.Kind.LIST) return keepList(source, body, response.request().url().toString());
            if (type.equals("list")) return "Bu linkte kanal listesi bulunamadı";
            return keepSingle(source, kind == M3u.Kind.STREAM);
        } catch (IOException e) {
            // Tek yayın linki o an yanıt vermese de kaydedilir; liste ise okunmadan eklenemez.
            boolean list = type.equals("list") || path.endsWith(".m3u") || url.contains("type=m3u");
            return list ? "Liste indirilemedi" : keepSingle(source, path.endsWith(".m3u8"));
        }
    }
    private String keepSingle(JSONObject source, boolean hls) throws JSONException {
        cache(source.getString("id")).delete();
        source.put("kind", "single").put("count", 1).put("hls", hls);
        return null;
    }
    private String keepList(JSONObject source, String body, String base) throws JSONException {
        int count = M3u.parse(body, base).size();
        if (count == 0) return "Listede oynatılabilir kanal yok";
        try (Writer w = new OutputStreamWriter(new FileOutputStream(cache(source.getString("id"))), StandardCharsets.UTF_8)) { w.write(body); }
        catch (IOException e) { return "Liste kaydedilemedi"; }
        source.put("kind", "list").put("count", count).put("base", base);
        return null;
    }

    /** İnternet adresinden gelen listeleri yeniden indirir. İndirilemeyenlerin eski hali kalır. */
    String refresh() {
        int done = 0, failed = 0;
        for (JSONObject s : sources()) {
            if (!s.optString("kind").equals("list") || s.optString("url").isEmpty()) continue;
            try {
                // "list" türüyle okunur: liste alınamazsa kayıtlı kopyaya dokunulmaz.
                String chosen = s.optString("type");
                s.put("type", "list");
                String error = resolve(s, "");
                s.put("type", chosen);
                if (error == null) {
                    synchronized (this) {
                        List<JSONObject> all = sources();
                        for (int i = 0; i < all.size(); i++) if (all.get(i).optString("id").equals(s.optString("id"))) all.set(i, s);
                        saveSources(all);
                    }
                    done++;
                } else failed++;
            } catch (JSONException e) { failed++; }
        }
        load();
        return done + failed == 0 ? "Yenilenecek liste yok" : done + " liste yenilendi" + (failed > 0 ? ", " + failed + " alınamadı" : "");
    }

    private static String read(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) { return ""; }
    }
    synchronized void load() {
        List<Item> out = new ArrayList<>();
        for (JSONObject s : sources()) {
            String id = s.optString("id"), category = s.optString("category");
            if (s.optString("kind").equals("list")) {
                for (M3u.Channel c : M3u.parse(read(cache(id)), s.optString("base"))) {
                    Item i = new Item();
                    i.name = c.name; i.url = c.url; i.logo = c.logo; i.source = id;
                    // Listenin kendi grubu önceliklidir; yoksa defterdeki kategori, o da yoksa liste adı.
                    i.group = !c.group.isEmpty() ? c.group : !category.isEmpty() ? category : s.optString("name");
                    i.referer = c.referer.isEmpty() ? s.optString("referer") : c.referer;
                    i.agent = c.agent.isEmpty() ? s.optString("agent") : c.agent;
                    out.add(i);
                    if (out.size() >= M3u.MAX_CHANNELS) break;
                }
            } else if (out.size() < M3u.MAX_CHANNELS) {
                Item i = new Item();
                i.name = s.optString("name"); i.url = s.optString("url"); i.logo = ""; i.source = id;
                i.group = category.isEmpty() ? DEFAULT_GROUP : category;
                i.referer = s.optString("referer"); i.agent = s.optString("agent"); i.hls = s.optBoolean("hls");
                JSONObject art = s.optJSONObject("art");
                if (art != null) {
                    i.poster = art.optString("poster"); i.backdrop = art.optString("backdrop"); i.year = art.optString("year");
                    i.score = art.optString("score"); i.kind = art.optString("kind"); i.overview = art.optString("overview");
                }
                out.add(i);
            }
        }
        items = Collections.unmodifiableList(out);
    }
}
