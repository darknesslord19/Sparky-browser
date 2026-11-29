package com.darkness.sparkybrowser;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Eşleşilen Sparky TV için kumanda paneli: sarma çubuğu, ses ve yön tuşları. */
final class TvRemote {
    private final MainActivity a;
    private final Tv tv;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Aktarma uzun sürebildiği için tuşlar ayrı sırada gönderilir. */
    private final ExecutorService keys = Executors.newSingleThreadExecutor();
    private final AtomicInteger waiting = new AtomicInteger();
    private Dialog panel;
    private TextView status, elapsed, total, hint;
    private SeekBar bar;
    private final List<View> volumeKeys = new ArrayList<>(), seekKeys = new ArrayList<>();
    private ImageView muteIcon;
    /** Çubuk sürüklenirken ve sarma sonrasında TV'den gelen konum uygulanmaz. */
    private boolean dragging;
    private long holdUntil, nextPoll;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (panel == null || !panel.isShowing() || a.isDestroyed()) return;
            main.postDelayed(this, 1000);
            // Uygulama arkadayken veya önceki istek sürerken sorulmaz.
            if (panel.getWindow().getDecorView().getWindowVisibility() == View.VISIBLE && waiting.get() == 0
                    && SystemClock.elapsedRealtime() >= nextPoll) press(null);
        }
    };

    TvRemote(MainActivity activity, Tv tv) { a = activity; this.tv = tv; }
    void close() { main.removeCallbacks(poll); keys.shutdownNow(); }

    void show() {
        LinearLayout head = a.line(); head.setPadding(a.dp(20), a.dp(14), a.dp(12), a.dp(8));
        LinearLayout names = a.column();
        names.addView(a.bold("Kumanda", 20));
        names.addView(a.oneLine(tv.name(), 13, a.th.dim));
        head.addView(names, BaseActivity.lp(0, -2, 1));
        ImageView close = a.iconButton(R.drawable.i_close, "Kapat", v -> panel.dismiss());
        head.addView(close, BaseActivity.lp(a.dp(44), a.dp(44), 0));

        LinearLayout body = a.column(); body.setPadding(a.dp(14), 0, a.dp(14), a.dp(16));
        status = a.oneLine("TV'ye bağlanılıyor…", 14, a.th.text);
        status.setGravity(Gravity.CENTER); status.setPadding(a.dp(6), 0, a.dp(6), a.dp(4));
        body.addView(status);
        body.addView(player());
        LinearLayout pad = a.column(); pad.setBackground(BaseActivity.round(0xFF1C1D21, a.dp(34)));
        pad.setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(14));
        View[][] rows = {
            {new View(a), key(R.drawable.rc_up, null, "Yukarı", "up", false), new View(a)},
            {key(R.drawable.rc_left, null, "Sol", "left", false), key(0, "OK", "Tamam", "ok", true), key(R.drawable.rc_right, null, "Sağ", "right", false)},
            {new View(a), key(R.drawable.rc_down, null, "Aşağı", "down", false), new View(a)},
            {key(R.drawable.rc_back, "Geri", "Geri", "back", false), key(R.drawable.rc_menu, "Menü", "Menü", "menu", false),
                key(R.drawable.rc_star, "Favori", "Favori", "fav", false)},
            {key(R.drawable.rc_plus, "Kanal", "Sonraki kanal", "chup", false), key(R.drawable.rc_playpause, "Oynat", "Oynat veya duraklat", "play", false),
                key(R.drawable.rc_minus, "Kanal", "Önceki kanal", "chdown", false)}};
        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = a.line();
            for (View v : rows[r]) {
                LinearLayout.LayoutParams p = BaseActivity.lp(0, a.dp(r < 3 ? 60 : 56), 1);
                p.setMargins(a.dp(4), a.dp(r == 3 ? 14 : 4), a.dp(4), a.dp(4));
                row.addView(v, p);
            }
            pad.addView(row);
        }
        body.addView(pad);
        panel = a.panel(head, body, null, -2);
        tv.recheck();
        dragging = false; holdUntil = 0; nextPoll = 0;
        main.removeCallbacks(poll);
        press(null);
        main.postDelayed(poll, 1000);
    }
    /** İlerleme çubuğu, 10 saniyelik atlama ve ses tuşları. */
    private View player() {
        volumeKeys.clear(); seekKeys.clear();
        LinearLayout box = a.column();
        LinearLayout line = a.line(); line.setPadding(a.dp(4), 0, a.dp(4), 0);
        elapsed = a.label("--:--", 12, a.th.dim); elapsed.setMinWidth(a.dp(44));
        total = a.label("--:--", 12, a.th.dim); total.setMinWidth(a.dp(44)); total.setGravity(Gravity.END);
        bar = new SeekBar(a);
        bar.setContentDescription("İlerleme çubuğu");
        bar.setProgressTintList(ColorStateList.valueOf(a.th.text));
        bar.setThumbTintList(ColorStateList.valueOf(a.th.text));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(a.th.dim));
        bar.setEnabled(false);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int value, boolean user) { if (user) elapsed.setText(clock(value * 1000L)); }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                // TV yeni konumu bildirene kadar çubuk eski yere sıçramasın.
                holdUntil = SystemClock.elapsedRealtime() + 1500;
                press("seek:" + s.getProgress() * 1000L);
            }
        });
        line.addView(elapsed); line.addView(bar, BaseActivity.lp(0, a.dp(40), 1)); line.addView(total);
        box.addView(line);
        hint = a.label("", 12, a.th.dim); hint.setGravity(Gravity.CENTER); hint.setVisibility(View.GONE);
        box.addView(hint);
        LinearLayout row = a.line(); row.setPadding(0, a.dp(4), 0, a.dp(10));
        View[] five = {
            key(R.drawable.rc_rew, "10 sn", "10 saniye geri", "rew", false),
            key(R.drawable.rc_voldown, "Ses −", "Sesi kıs", "voldown", false),
            key(R.drawable.rc_mute, "Sessiz", "Sesi kapat veya aç", "mute", false),
            key(R.drawable.rc_volup, "Ses +", "Sesi aç", "volup", false),
            key(R.drawable.rc_ffw, "10 sn", "10 saniye ileri", "ffw", false)};
        seekKeys.add(five[0]); seekKeys.add(five[4]);
        for (int i = 1; i <= 3; i++) volumeKeys.add(five[i]);
        muteIcon = (ImageView) ((LinearLayout) five[2]).getChildAt(0);
        for (View v : five) {
            LinearLayout.LayoutParams p = BaseActivity.lp(0, a.dp(56), 1);
            p.setMargins(a.dp(3), 0, a.dp(3), 0);
            row.addView(v, p);
        }
        enable(seekKeys, false); enable(volumeKeys, false);
        box.addView(row);
        return box;
    }
    private static void enable(List<View> views, boolean on) {
        for (View v : views) { v.setEnabled(on); v.setAlpha(on ? 1f : 0.35f); }
    }
    private static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
    private void update(JSONObject state) {
        String name = state.optString("playing");
        boolean current = state.has("duration"), watching = state.optBoolean("watching", true);
        String volume = !current ? "" : state.optBoolean("muted") ? "Ses kapalı"
            : (state.optBoolean("appVolume") ? "Uygulama sesi %" : "Ses %") + state.optInt("volume");
        status.setText(name.isEmpty() || !watching ? "TV'de: menü" : "TV'de: " + name);
        int length = (int) Math.min(Integer.MAX_VALUE, state.optLong("duration") / 1000);
        bar.setEnabled(length > 0);
        enable(seekKeys, length > 0);
        enable(volumeKeys, current);
        muteIcon.setColorFilter(state.optBoolean("muted") ? Theme.ACCENT : Color.WHITE);
        if (!dragging && SystemClock.elapsedRealtime() >= holdUntil) {
            long at = state.optLong("position");
            bar.setMax(Math.max(1, length));
            bar.setProgress(length > 0 ? (int) Math.min(length, at / 1000) : 0);
            elapsed.setText(length > 0 ? clock(at) : "--:--");
            total.setText(length > 0 ? clock(length * 1000L) : "--:--");
        }
        String note = !current ? "Sarma ve ses için TV'deki Sparky TV'yi güncelle"
            : !watching ? volume : state.optBoolean("live") ? "Canlı yayın, sarılamaz  •  " + volume
            : length > 0 ? volume : "Sarma için video bekleniyor  •  " + volume;
        hint.setText(note);
        hint.setVisibility(View.VISIBLE);
    }
    private View key(int res, String label, String description, String command, boolean primary) {
        LinearLayout l = a.column(); l.setGravity(Gravity.CENTER);
        l.setBackground(new RippleDrawable(ColorStateList.valueOf(0x440AA9E8),
            BaseActivity.round(primary ? Color.WHITE : 0xFF2D2F36, a.dp(primary ? 40 : 18)), null));
        if (res != 0) {
            int size = a.dp(label == null ? 28 : 22);
            l.addView(a.icon(res, Color.WHITE), BaseActivity.lp(size, size, 0));
        }
        if (label != null) {
            TextView t = a.label(label, res == 0 ? 18 : 11, primary ? 0xFF18181B : Color.WHITE);
            t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); t.setGravity(Gravity.CENTER);
            if (res != 0) t.setPadding(0, a.dp(4), 0, 0);
            l.addView(t, BaseActivity.lp(-1, -2, 0));
        }
        l.setFocusable(true); l.setContentDescription(description);
        l.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); press(command); });
        return l;
    }
    /** command null ise yalnızca TV'nin durumu sorulur. */
    private void press(String command) {
        // TV yanıt vermezken basılan tuşlar birikip sonradan topluca gitmesin.
        if (keys.isShutdown() || waiting.get() >= 3) return;
        waiting.incrementAndGet();
        keys.execute(() -> {
            JSONObject state = null;
            String error = null;
            try {
                if (command != null) { tv.request("/key", command, 4000); Thread.sleep(command.startsWith("seek:") ? 400 : 150); }
                state = new JSONObject(tv.request("/status", "", 4000));
            } catch (Tv.Problem e) { error = e.getMessage(); }
            catch (IOException | JSONException e) { error = "TV'ye ulaşılamadı"; }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            waiting.decrementAndGet();
            JSONObject got = state;
            String message = error;
            main.post(() -> {
                tv.stopSearch();
                if (a.isDestroyed() || panel == null || !panel.isShowing()) return;
                if (got != null) { nextPoll = 0; update(got); return; }
                if (message == null) return;
                // Ulaşılamayan TV daha seyrek sorulur.
                nextPoll = SystemClock.elapsedRealtime() + 6000;
                status.setText(message);
                bar.setEnabled(false);
                enable(seekKeys, false);
            });
        });
    }
}
