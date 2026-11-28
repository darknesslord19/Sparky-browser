package com.darkness.sparkybrowser;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** M3U8 parçalarını tek dosyada birleştirip İndirilenler'e yazar. Uygulama kapatılırsa indirme yarıda kalır. */
final class HlsDownload {
    private static final ExecutorService QUEUE = Executors.newSingleThreadExecutor();
    /** İndirme kimliği -> ilerleme yazısı. */
    static final Map<Long, String> ACTIVE = new ConcurrentHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void start(Context context, Store store, String browser, String url, Hls.Headers headers, boolean record) {
        Context app = context.getApplicationContext();
        long id = -System.currentTimeMillis();
        String base = "video_" + System.currentTimeMillis(), host = Uri.parse(url).getHost(), key = "dl_" + browser;
        ACTIVE.put(id, "Sırada…");
        if (record) {
            JSONArray a = store.list(key);
            a.put(Store.obj("id", id, "name", base + ".ts", "host", host, "hls", true, "time", System.currentTimeMillis()));
            store.save(key, a);
        }
        Toast.makeText(app, "M3U8 indirme sıraya alındı. İndirme bitene kadar uygulamayı kapatma.", Toast.LENGTH_LONG).show();
        QUEUE.execute(() -> {
            Uri item = null; File file = null;
            try {
                Hls.Plan plan = Hls.plan(url, headers);
                String name = base + (plan.mp4 ? ".mp4" : ".ts"), mime = plan.mp4 ? "video/mp4" : "video/mp2t";
                OutputStream out;
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    item = app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    if (item == null) throw new IOException("Dosya oluşturulamadı");
                    out = app.getContentResolver().openOutputStream(item);
                } else {
                    file = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name);
                    out = new FileOutputStream(file);
                }
                if (out == null) throw new IOException("Dosya açılamadı");
                long size;
                try (OutputStream o = out) {
                    size = Hls.save(plan, headers, o, (done, all) -> ACTIVE.put(id, "İndiriliyor %" + (done * 100 / all)));
                }
                if (item != null) {
                    ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    ContentResolver r = app.getContentResolver(); r.update(item, v, null, null);
                }
                String uri = item != null ? item.toString() : "";
                finish(app, store, key, id, name, uri, size, null);
            } catch (IOException | RuntimeException e) {
                if (item != null) app.getContentResolver().delete(item, null, null);
                if (file != null) file.delete();
                finish(app, store, key, id, null, "", 0, e.getMessage() == null ? "İndirme başarısız" : e.getMessage());
            }
        });
    }
    private static void finish(Context app, Store store, String key, long id, String name, String uri, long size, String error) {
        MAIN.post(() -> {
            ACTIVE.remove(id);
            JSONArray a = store.list(key);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o.optLong("id") != id) continue;
                if (error == null) { Store.set(o, "name", name); Store.set(o, "uri", uri); Store.set(o, "size", size); }
                else Store.set(o, "error", error);
                store.save(key, a);
                break;
            }
            Toast.makeText(app, error == null ? name + " indirildi" : error, Toast.LENGTH_LONG).show();
        });
    }
}
