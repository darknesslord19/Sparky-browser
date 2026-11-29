package com.darkness.sparkybrowser;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** TMDB araması ve afiş görselleri. Yalnızca kullanıcı kendi anahtarını girdiyse istek gönderilir. */
final class Tmdb {
    private static final String API = "https://api.themoviedb.org/3";
    private static final String IMAGES = "https://image.tmdb.org/t/p/";

    /** Kullanıcıya gösterilecek açıklamayı taşır. */
    static final class Problem extends IOException {
        final boolean badKey;
        Problem(String message, boolean badKey) { super(message); this.badKey = badKey; }
    }

    private final SharedPreferences prefs;
    Tmdb(Context c) { prefs = c.getSharedPreferences("tmdb", Context.MODE_PRIVATE); }
    String key() { return prefs.getString("key", ""); }
    boolean ready() { return !key().isEmpty(); }
    void setKey(String key) { prefs.edit().putString("key", key).apply(); }

    /** 32 haneli API anahtarı veya "okuma erişim jetonu". */
    static boolean looksValid(String key) {
        return key.matches("[0-9a-fA-F]{32}") || key.length() < 2000 && key.matches("eyJ[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+");
    }
    private static JSONObject get(String key, String path, String query) throws IOException {
        boolean token = key.startsWith("eyJ");
        String address = API + path + "?" + query + (token ? "" : "&api_key=" + key);
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(address).openConnection();
            try {
                h.setConnectTimeout(8000); h.setReadTimeout(12000);
                h.setRequestProperty("Accept", "application/json");
                if (token) h.setRequestProperty("Authorization", "Bearer " + key);
                int status = h.getResponseCode();
                if (status == 401) throw new Problem("TMDB anahtarı geçersiz", true);
                if (status != 200) throw new Problem("TMDB yanıt vermedi (" + status + ")", false);
                try (InputStream in = h.getInputStream()) {
                    return new JSONObject(new String(read(in, 1024 * 1024), StandardCharsets.UTF_8));
                }
            } finally { h.disconnect(); }
        } catch (Problem e) {
            throw e;
        } catch (IOException | JSONException e) {
            // Özgün hata anahtarı içeren adresi taşıyabildiği için iletilmez.
            throw new Problem("TMDB'ye ulaşılamadı. İnternet bağlantını kontrol et.", false);
        }
    }
    private static byte[] read(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) { out.write(b, 0, n); if (out.size() > max) throw new IOException("büyük yanıt"); }
        return out.toByteArray();
    }
    /** Arka planda çağrılır. */
    static void check(String key) throws IOException { get(key, "/authentication", "language=tr-TR"); }

    private static String text(JSONObject o, String name) { return o.isNull(name) ? "" : o.optString(name); }
    private static String image(String size, String path) { return path.matches("/[A-Za-z0-9_.\\-]+") ? IMAGES + size + path : ""; }

    /** Film ve dizi sonuçları. Arka planda çağrılır. */
    List<JSONObject> search(String query) throws IOException {
        JSONArray found = get(key(), "/search/multi", "language=tr-TR&include_adult=false&query=" + URLEncoder.encode(query, "UTF-8"))
            .optJSONArray("results");
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; found != null && i < found.length() && out.size() < 12; i++) {
            JSONObject o = found.optJSONObject(i);
            if (o == null) continue;
            boolean movie = o.optString("media_type").equals("movie");
            if (!movie && !o.optString("media_type").equals("tv")) continue;
            String title = text(o, movie ? "title" : "name"), date = text(o, movie ? "release_date" : "first_air_date");
            if (title.isEmpty()) continue;
            double score = o.optDouble("vote_average", 0);
            out.add(Store.obj("title", LinkBook.cut(title, 80), "original", text(o, movie ? "original_title" : "original_name"),
                "year", date.length() >= 4 ? date.substring(0, 4) : "", "kind", movie ? "Film" : "Dizi",
                "score", o.optInt("vote_count") > 0 && score > 0 ? String.format(new Locale("tr"), "%.1f", score) : "",
                "overview", LinkBook.cut(text(o, "overview"), 500),
                "poster", image("w342", text(o, "poster_path")), "backdrop", image("w780", text(o, "backdrop_path"))));
        }
        return out;
    }
    /** Emin olunan eşleşme; yoksa null. */
    static JSONObject best(Titles.Query query, List<JSONObject> results) {
        String[] titles = new String[results.size()], originals = new String[results.size()], years = new String[results.size()];
        for (int i = 0; i < results.size(); i++) {
            titles[i] = results.get(i).optString("title"); originals[i] = results.get(i).optString("original"); years[i] = results.get(i).optString("year");
        }
        int at = Titles.pick(query, titles, originals, years);
        return at < 0 ? null : results.get(at);
    }
    /** "★ 7,4 • 2026 • Film" */
    static String summary(JSONObject art) {
        StringBuilder s = new StringBuilder();
        if (!art.optString("score").isEmpty()) s.append("★ ").append(art.optString("score"));
        for (String part : new String[]{art.optString("year"), art.optString("kind")})
            if (!part.isEmpty()) s.append(s.length() > 0 ? " • " : "").append(part);
        return s.toString();
    }

    // ---------- Küçük görseller ----------
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final ExecutorService LOADER = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Yalnızca TMDB görsel adresleri yüklenir. */
    static void show(String url, ImageView view, Runnable loaded) {
        view.setTag(url);
        if (!url.startsWith(IMAGES)) return;
        Bitmap cached = CACHE.get(url);
        if (cached != null) { view.setImageBitmap(cached); loaded.run(); return; }
        LOADER.execute(() -> {
            Bitmap b = CACHE.get(url);
            if (b == null) {
                try {
                    HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                    h.setConnectTimeout(8000); h.setReadTimeout(12000);
                    try (InputStream in = h.getInputStream()) {
                        byte[] data = read(in, 1024 * 1024);
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = 2; o.inPreferredConfig = Bitmap.Config.RGB_565;
                        b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    } finally { h.disconnect(); }
                } catch (IOException | RuntimeException ignored) {}
            }
            if (b == null) return;
            CACHE.put(url, b);
            Bitmap got = b;
            MAIN.post(() -> { if (url.equals(view.getTag())) { view.setImageBitmap(got); loaded.run(); } });
        });
    }
}
