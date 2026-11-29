package com.darkness.sparkytv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import okhttp3.Request;
import okhttp3.Response;

/** TV ekranı için ortak görünüm parçaları. */
final class Ui {
    static final int BG = 0xFF0C0D10, PANEL = 0xFF14161A, CARD = 0xFF1A1C21, DIM = 0xFFA1A1AA, ACCENT = 0xFFFFFFFF, DARK = 0xFF0C0D10;
    private static final int[] COLORS = {0xFF2A2C33, 0xFF33363E, 0xFF3C3F48, 0xFF26282E, 0xFF43464F, 0xFF303239};

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    static GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }
    static TextView text(Context c, String s, float size, int color) {
        TextView t = new TextView(c); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    static TextView bold(Context c, String s, float size) {
        TextView t = text(c, s, size, Color.WHITE); t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); return t;
    }
    static TextView line(TextView t) {
        t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); return t;
    }
    /** Kumanda üzerindeyken beyaza dönen düğme. */
    static TextView button(Context c, String s, Runnable click) {
        TextView t = bold(c, s, 16);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(c, 18), dp(c, 11), dp(c, 18), dp(c, 11));
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable on = round(Color.WHITE, dp(c, 24));
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[0], round(0xFF24262C, dp(c, 24)));
        t.setBackground(bg);
        t.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{DARK, Color.WHITE}));
        t.setFocusable(true); t.setClickable(true);
        t.setOnClickListener(v -> click.run());
        return t;
    }
    /** Yalnızca simgeli yuvarlak düğme; kumanda üzerindeyken beyaza döner. */
    static ImageView iconButton(Context c, int res, String name, Runnable click) {
        ImageView i = new ImageView(c); i.setImageResource(res); i.setContentDescription(name);
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable on = round(Color.WHITE, 0); on.setShape(GradientDrawable.OVAL);
        GradientDrawable off = round(0x1FFFFFFF, 0); off.setShape(GradientDrawable.OVAL);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{android.R.attr.state_pressed}, on);
        bg.addState(new int[0], off);
        i.setBackground(bg);
        i.setImageTintList(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
            new int[]{DARK, DARK, Color.WHITE}));
        int pad = dp(c, 9); i.setPadding(pad, pad, pad, pad);
        i.setFocusable(true); i.setClickable(true);
        i.setOnClickListener(v -> click.run());
        return i;
    }
    /** Yuvarlak simge ve altında adı olan oynatıcı düğmesi; kumanda üzerindeyken simge beyaza döner. */
    static final class Control {
        final android.widget.LinearLayout view;
        final ImageView icon;
        final TextView caption;
        Control(Context c, int res, String name, int diameter, Runnable click) {
            view = new LinearLayout(c); view.setOrientation(LinearLayout.VERTICAL); view.setGravity(Gravity.CENTER_HORIZONTAL);
            view.setFocusable(true); view.setClickable(true); view.setContentDescription(name);
            icon = new ImageView(c); icon.setImageResource(res);
            icon.setDuplicateParentStateEnabled(true);
            StateListDrawable bg = new StateListDrawable();
            GradientDrawable on = round(Color.WHITE, 0); on.setShape(GradientDrawable.OVAL);
            GradientDrawable off = round(0x24FFFFFF, 0); off.setShape(GradientDrawable.OVAL); off.setStroke(dp(c, 1), 0x33FFFFFF);
            bg.addState(new int[]{android.R.attr.state_focused}, on);
            bg.addState(new int[]{android.R.attr.state_pressed}, on);
            bg.addState(new int[0], off);
            icon.setBackground(bg);
            ColorStateList tint = new ColorStateList(new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
                new int[]{DARK, DARK, Color.WHITE});
            icon.setImageTintList(tint);
            int pad = dp(c, diameter * 0.27f);
            icon.setPadding(pad, pad, pad, pad);
            FrameLayout holder = new FrameLayout(c); holder.setDuplicateParentStateEnabled(true);
            holder.addView(icon, new FrameLayout.LayoutParams(dp(c, diameter), dp(c, diameter), Gravity.CENTER));
            // Farklı boydaki düğmelerin merkezleri aynı hizada kalır. Seçili düğme %10 büyüdüğü için
            // alan en büyük düğmeden (66 dp) yüksek olmalı, yoksa daire üstten ve alttan kesilir.
            holder.setClipChildren(false); view.setClipChildren(false);
            view.addView(holder, new LinearLayout.LayoutParams(-1, dp(c, 78)));
            caption = line(text(c, name, 12, 0xFFB4B4BC)); caption.setGravity(Gravity.CENTER); caption.setPadding(0, dp(c, 4), 0, 0);
            view.addView(caption, new LinearLayout.LayoutParams(-1, -2));
            view.setOnFocusChangeListener((v, focused) -> {
                caption.setTextColor(focused ? Color.WHITE : 0xFFB4B4BC);
                caption.setTypeface(focused ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
                icon.animate().scaleX(focused ? 1.1f : 1f).scaleY(focused ? 1.1f : 1f).setDuration(120);
            });
            view.setOnClickListener(v -> click.run());
        }
        void set(int res, String name) {
            icon.setImageResource(res); caption.setText(name); view.setContentDescription(name);
        }
    }
    /** Liste ve ızgarada seçili öğenin çerçevesi; yalnızca odak o listedeyken görünür. */
    static Drawable selector(Context c) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable on = round(0x26FFFFFF, dp(c, 12)); on.setStroke(dp(c, 3), ACCENT);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[0], new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        return s;
    }
    static ListView list(Context c) {
        ListView l = new ListView(c);
        l.setSelector(selector(c)); l.setDrawSelectorOnTop(true); l.setDivider(null); l.setCacheColorHint(0);
        l.setVerticalScrollBarEnabled(false); l.setItemsCanFocus(false);
        return l;
    }

    /** Solda ad, sağda küçük değer gösteren satır listesi. */
    static final class Rows extends BaseAdapter {
        final List<String[]> rows = new ArrayList<>();
        private final Context c;
        private final float size;
        Rows(Context c, float size) { this.c = c; this.size = size; }
        void add(String label, String value) { rows.add(new String[]{label, value}); }
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            LinearLayout l = (LinearLayout) old;
            if (l == null) {
                l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); l.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
                l.addView(line(text(c, "", size, Color.WHITE)), new LinearLayout.LayoutParams(0, -2, 1));
                TextView v = line(text(c, "", size - 2, DIM)); v.setPadding(dp(c, 8), 0, 0, 0); v.setMaxWidth(dp(c, 220));
                l.addView(v);
            }
            ((TextView) l.getChildAt(0)).setText(rows.get(i)[0]);
            ((TextView) l.getChildAt(1)).setText(rows.get(i)[1]);
            return l;
        }
    }

    /** Kanal logolarını arka planda yükler; logo yoksa baş harfler gösterilir. */
    static final class Logos {
        private final ExecutorService pool = Executors.newFixedThreadPool(3);
        private final Handler main = new Handler(Looper.getMainLooper());
        private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(
                (int) Math.min(24L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8)) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
        };
        private final Set<String> failed = new HashSet<>(), loading = new HashSet<>();

        void show(Library.Item item, ImageView image, TextView initials, Runnable loaded) {
            Bitmap b = item.logo.isEmpty() ? null : cache.get(item.logo);
            image.setImageBitmap(b);
            String name = item.name.trim();
            initials.setText(b != null ? "" : name.substring(0, Math.min(2, name.length())).toUpperCase(new Locale("tr")));
            image.setBackground(round(b != null ? 0xFF2A2D34 : COLORS[(item.group.hashCode() & 0x7fffffff) % COLORS.length], dp(image.getContext(), 9)));
            if (b != null || !item.logo.startsWith("http") || failed.contains(item.logo) || !loading.add(item.logo)) return;
            String url = item.logo;
            pool.execute(() -> {
                Bitmap got = fetch(url, 320, Bitmap.Config.ARGB_8888);
                main.post(() -> {
                    loading.remove(url);
                    if (got == null) failed.add(url); else { cache.put(url, got); loaded.run(); }
                });
            });
        }
        /** Afiş ve arka plan görseli; hazır değilse indirilince loaded çağrılır. */
        void art(String url, ImageView image, int maxSide, Runnable loaded) {
            Bitmap b = url.isEmpty() ? null : cache.get(url);
            image.setImageBitmap(b);
            if (b != null || url.isEmpty() || failed.contains(url) || !loading.add(url)) return;
            pool.execute(() -> {
                Bitmap got = fetch(url, maxSide, Bitmap.Config.RGB_565);
                main.post(() -> {
                    loading.remove(url);
                    if (got == null) failed.add(url); else { cache.put(url, got); loaded.run(); }
                });
            });
        }
        private static Bitmap fetch(String url, int maxSide, Bitmap.Config config) {
            try {
                okhttp3.Call call = Library.HTTP.newCall(new Request.Builder().url(url).build());
                call.timeout().timeout(15, java.util.concurrent.TimeUnit.SECONDS);
                try (Response r = call.execute()) {
                    if (!r.isSuccessful() || r.body() == null) return null;
                    InputStream in = r.body().byteStream();
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); if (out.size() > 700 * 1024) return null; }
                    byte[] data = out.toByteArray();
                    BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    int sample = 1;
                    while (Math.max(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2;
                    o.inJustDecodeBounds = false; o.inSampleSize = sample; o.inPreferredConfig = config;
                    return BitmapFactory.decodeByteArray(data, 0, data.length, o);
                }
            } catch (java.io.IOException | RuntimeException e) { return null; }
        }
    }
}
