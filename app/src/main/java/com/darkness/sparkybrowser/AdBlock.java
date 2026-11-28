package com.darkness.sparkybrowser;

import android.content.Context;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Yerleşik küçük liste ve cihaza indirilen herkese açık filtre listeleri. */
final class AdBlock {
    private static final String[][] LISTS = {
        {"easylist.txt", "https://easylist.to/easylist/easylist.txt"},
        {"easyprivacy.txt", "https://easylist.to/easylist/easyprivacy.txt"},
        {"turkce.txt", "https://raw.githubusercontent.com/AdguardTeam/FiltersRegistry/master/filters/filter_13_Turkish/filter.txt"}};
    private static final long FRESH = 4L * 24 * 60 * 60 * 1000;
    private static final int LIMIT = 12 * 1024 * 1024;
    private static final Set<String> BUILT_IN = new HashSet<>(Arrays.asList(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagservices.com", "adservice.google.com", "adnxs.com", "adsrvr.org", "taboola.com",
        "outbrain.com", "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com", "openx.net",
        "popads.net", "popcash.net", "propellerads.com", "adsterra.com", "exoclick.com", "scorecardresearch.com",
        "amazon-adsystem.com", "moatads.com", "adform.net", "smartadserver.com", "mgid.com",
        "hotjar.com", "quantserve.com", "zedo.com", "juicyads.com", "trafficjunky.net"));
    private static volatile Filters filters = new Filters();
    private static volatile boolean busy;
    private static boolean loaded;
    private static long lastTry;

    static boolean blocked(String host, String pageHost) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        Filters f = filters;
        if (Filters.covers(f.allowed, h)) return false;
        return Filters.covers(BUILT_IN, h) || f.blocks(h, pageHost);
    }
    /** Yeni pencerede açılmaya çalışan reklam adresi. */
    static boolean blockedPopup(String host) {
        return host != null && (blocked(host, null) || Filters.covers(filters.popup, host.toLowerCase(Locale.ROOT)));
    }
    static List<String> selectors(String host) { return filters.selectors(host); }
    static int ruleCount() { Filters f = filters; return BUILT_IN.size() + f.always.size() + f.thirdParty.size(); }
    /** En eski listenin indirilme zamanı; eksik liste varsa 0. */
    static long updatedAt(Context c) {
        long oldest = Long.MAX_VALUE;
        for (String[] l : LISTS) oldest = Math.min(oldest, new File(c.getFilesDir(), l[0]).lastModified());
        return oldest;
    }
    /** Listeleri arka planda yükler; eskidiyse (veya force) yeniden indirir. */
    static synchronized void refresh(Context context, boolean force, Runnable done) {
        if (busy) return;
        long now = System.currentTimeMillis();
        // İndirme başarısız olursa her açılışta değil, en erken bir saat sonra denenir.
        boolean stale = force || now - updatedAt(context) > FRESH && now - lastTry > 60 * 60 * 1000;
        if (stale) lastTry = now;
        if (loaded && !stale) return;
        busy = true;
        Context c = context.getApplicationContext();
        new Thread(() -> {
            try {
                if (!loaded) { load(c); loaded = true; }
                if (stale) {
                    boolean changed = false;
                    for (String[] l : LISTS) changed |= download(l[1], new File(c.getFilesDir(), l[0]));
                    if (changed) load(c);
                }
            } finally {
                busy = false;
                if (done != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(done);
            }
        }, "filtreler").start();
    }
    private static void load(Context c) {
        Filters f = new Filters();
        for (String[] l : LISTS) {
            File file = new File(c.getFilesDir(), l[0]);
            if (!file.exists()) continue;
            try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) { f.read(in); }
            catch (IOException ignored) {}
        }
        filters = f;
    }
    private static boolean download(String address, File target) {
        File part = new File(target.getPath() + ".part");
        HttpsURLConnection h = null;
        try {
            h = (HttpsURLConnection) new URL(address).openConnection();
            h.setConnectTimeout(15000); h.setReadTimeout(30000);
            if (h.getResponseCode() != 200) return false;
            int total = 0;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] b = new byte[16384]; int n;
                while ((n = in.read(b)) > 0) {
                    total += n;
                    if (total > LIMIT) throw new IOException("liste çok büyük");
                    out.write(b, 0, n);
                }
            }
            return total > 1000 && part.renameTo(target);
        } catch (IOException e) { return false; }
        finally { if (h != null) h.disconnect(); part.delete(); }
    }
}
