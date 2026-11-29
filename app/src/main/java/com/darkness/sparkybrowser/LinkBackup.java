package com.darkness.sparkybrowser;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Link listesinin yedek dosyası: İndirilenler/Sparky browser klasörüne yazılan JSON.
 * Dosyaya yalnızca linkler, kategoriler ve afiş bilgisi girer; TMDB anahtarı ve TV eşleşmesi girmez.
 */
final class LinkBackup {
    static final String FOLDER = "Sparky browser";
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final String[] LINK_KEYS = {"id", "name", "url", "type", "category", "format"};
    private static final String[] ART_KEYS = {"title", "poster", "backdrop", "year", "score", "kind", "overview"};

    static String build(JSONArray links, List<String> categories, int film) throws JSONException {
        JSONArray out = new JSONArray();
        for (int i = 0; i < links.length(); i++) {
            JSONObject from = links.getJSONObject(i), to = new JSONObject();
            for (String k : LINK_KEYS) to.put(k, from.optString(k));
            to.put("time", from.optLong("time"));
            if (from.has("art")) to.put("art", from.getJSONObject("art"));
            if (from.has("artFor")) to.put("artFor", from.optString("artFor"));
            if (from.optBoolean("artOff")) to.put("artOff", true);
            out.put(to);
        }
        return new JSONObject().put("app", "sparky-browser").put("kind", "links").put("version", 1)
            .put("categories", new JSONArray(categories)).put("film", film).put("links", out).toString(2);
    }

    /** Dosyayı oluşturur, gerekirse klasörü de açar. Android 9 ve öncesinde depolama izni gerekir. */
    static String write(Context c, String text) throws IOException {
        String name = "linkler-" + new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(new Date()) + ".json";
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver r = c.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri item = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (item == null) throw new IOException("Dosya oluşturulamadı");
            boolean done = false;
            try {
                try (OutputStream out = r.openOutputStream(item)) {
                    if (out == null) throw new IOException("Dosya açılamadı");
                    out.write(bytes);
                }
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                r.update(item, ready, null, null);
                done = true;
            } finally {
                if (!done) r.delete(item, null, null);
            }
        } else {
            File folder = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Klasör oluşturulamadı");
            File file = new File(folder, name);
            try (OutputStream out = new FileOutputStream(file)) { out.write(bytes); }
            MediaScannerConnection.scanFile(c, new String[]{file.getPath()}, null, null);
        }
        return name;
    }

    static final class Content {
        /** Temizlenmiş kayıtlar; link denetimi geri yüklerken yapılır. */
        final List<JSONObject> links = new ArrayList<>();
        final List<String> categories = new ArrayList<>();
        int film;
        int valid() {
            int n = 0;
            for (JSONObject o : links) if (LinkBook.validUrl(o.optString("url"))) n++;
            return n;
        }
    }

    /** Dosya Sparky link yedeği değilse veya okunamıyorsa IOException. */
    static Content read(Context c, Uri uri) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Dosya açılamadı");
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) {
                bytes.write(b, 0, n);
                if (bytes.size() > MAX_BYTES) throw new IOException("Dosya çok büyük");
            }
        } catch (SecurityException e) { throw new IOException("Dosya açılamadı"); }
        try {
            JSONObject root = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            if (!root.optString("app").equals("sparky-browser") || !root.optString("kind").equals("links"))
                throw new IOException("Bu bir Sparky link yedeği değil");
            Content out = new Content();
            out.film = Math.max(0, Math.min(999999, root.optInt("film")));
            JSONArray categories = root.optJSONArray("categories");
            if (categories != null) for (int i = 0; i < categories.length() && i < 100; i++) out.categories.add(categories.optString(i));
            JSONArray links = root.getJSONArray("links");
            for (int i = 0; i < links.length() && i < 5000; i++) {
                JSONObject o = links.optJSONObject(i);
                if (o != null) out.links.add(clean(o));
            }
            return out;
        } catch (JSONException e) { throw new IOException("Yedek dosyası bozuk"); }
    }
    private static JSONObject clean(JSONObject from) throws JSONException {
        String url = from.optString("url").trim(), type = from.optString("type"), format = from.optString("format");
        JSONObject to = new JSONObject().put("url", url).put("id", from.optString("id"))
            .put("name", LinkBook.cut(from.optString("name"), 80))
            .put("type", type.equals("single") || type.equals("list") ? type : "auto")
            .put("category", from.optString("category"))
            .put("format", format.matches("[A-Z0-9]{1,8}") ? format : LinkBook.format(url))
            .put("time", from.optLong("time")).put("tv", false);
        JSONObject art = from.optJSONObject("art");
        if (art != null) {
            JSONObject kept = new JSONObject();
            for (String k : ART_KEYS) kept.put(k, LinkBook.cut(art.optString(k), 1000));
            if (!kept.optString("title").isEmpty()) to.put("art", kept);
        }
        if (from.has("artFor")) to.put("artFor", LinkBook.cut(from.optString("artFor"), 80));
        if (from.optBoolean("artOff")) to.put("artOff", true);
        return to;
    }
}
