package com.darkness.sparkybrowser;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Eşleşilen Sparky TV için kumanda paneli; tuş düzeni Sparky Link ile aynıdır. */
final class TvRemote {
    private final MainActivity a;
    private final Tv tv;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Aktarma uzun sürebildiği için tuşlar ayrı sırada gönderilir. */
    private final ExecutorService keys = Executors.newSingleThreadExecutor();
    private final AtomicInteger waiting = new AtomicInteger();
    private Dialog panel;
    private TextView status;

    TvRemote(MainActivity activity, Tv tv) { a = activity; this.tv = tv; }
    void close() { keys.shutdownNow(); }

    void show() {
        LinearLayout head = a.line(); head.setPadding(a.dp(20), a.dp(14), a.dp(12), a.dp(8));
        LinearLayout names = a.column();
        names.addView(a.bold("Kumanda", 20));
        names.addView(a.oneLine(tv.name(), 13, a.th.dim));
        head.addView(names, BaseActivity.lp(0, -2, 1));
        ImageView close = a.iconButton(R.drawable.i_close, "Kapat", v -> panel.dismiss());
        head.addView(close, BaseActivity.lp(a.dp(44), a.dp(44), 0));

        LinearLayout body = a.column(); body.setPadding(a.dp(14), a.dp(4), a.dp(14), a.dp(16));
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
                LinearLayout.LayoutParams p = BaseActivity.lp(0, a.dp(r < 3 ? 66 : 62), 1);
                p.setMargins(a.dp(4), a.dp(r == 3 ? 14 : 4), a.dp(4), a.dp(4));
                row.addView(v, p);
            }
            pad.addView(row);
        }
        body.addView(pad);
        status = a.label("TV'ye bağlanılıyor…", 14, a.th.dim);
        status.setGravity(Gravity.CENTER); status.setPadding(0, a.dp(12), 0, 0);
        status.setMinLines(2);
        body.addView(status);
        panel = a.panel(head, body, null, -2);
        tv.recheck();
        press(null);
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
    /** command null ise yalnızca TV'de oynayan kanal sorulur. */
    private void press(String command) {
        // TV yanıt vermezken basılan tuşlar birikip sonradan topluca gitmesin.
        if (keys.isShutdown() || waiting.get() >= 3) return;
        waiting.incrementAndGet();
        keys.execute(() -> {
            String playing = null, error = null;
            try {
                if (command != null) { tv.request("/key", command, 4000); Thread.sleep(150); }
                playing = new JSONObject(tv.request("/status", "", 4000)).optString("playing");
            } catch (Tv.Problem e) { error = e.getMessage(); }
            catch (IOException | JSONException e) { error = "TV'ye ulaşılamadı"; }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            waiting.decrementAndGet();
            String name = playing, message = error;
            main.post(() -> {
                tv.stopSearch();
                if (a.isDestroyed() || panel == null || !panel.isShowing()) return;
                status.setText(message != null ? message : name == null || name.isEmpty() ? "TV'de: menü" : "TV'de: " + name);
            });
        });
    }
}
