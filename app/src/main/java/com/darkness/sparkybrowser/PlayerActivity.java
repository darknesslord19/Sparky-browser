package com.darkness.sparkybrowser;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.util.Rational;
import android.view.*;
import android.webkit.CookieManager;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import java.lang.ref.WeakReference;
import java.util.*;
import okhttp3.OkHttpClient;
import okhttp3.Request;

/** Sparky Player: HLS, DASH ve düz video/ses oynatır. */
@SuppressLint({"UnsafeOptInUsageError", "ClickableViewAccessibility"})
public class PlayerActivity extends Activity {
    /** Parolalı tarayıcıda kullanıcı oynatıcıdayken uygulamadan ayrıldı. */
    static final int LEFT = RESULT_FIRST_USER;
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
    private static final String[] RESIZE = {"Sığdır", "Doldur", "Uzat"};
    private static final int[] RESIZE_MODES = {AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL};
    private static final long HIDE_AFTER = 3500;
    private static WeakReference<PlayerActivity> current = new WeakReference<>(null);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private PlayerView view;
    private FrameLayout root, controls, sheetHolder;
    private LinearLayout tools, problem, meterLeft, meterRight;
    private View meterLeftFill, meterRightFill;
    private ImageView playButton, rewind, forward, fullButton, unlock;
    private TextView subtitle, time, liveBadge, toast;
    private SeekBar seek;
    private ProgressBar spinner;

    private long position;
    private float speed = 1f;
    private int resize, sleepMinutes;
    private String quality = "Otomatik";
    private TrackSelectionParameters selection;
    private boolean locked, seeking, started, wantsPlay = true;

    private final Runnable hide = () -> showControls(false);
    private final Runnable hideToast = () -> toast.setVisibility(View.GONE);
    private final Runnable hideUnlock = () -> unlock.setVisibility(View.GONE);
    private final Runnable sleep = () -> { sleepMinutes = 0; wantsPlay = false; if (player != null) player.pause(); flash("Uyku zamanlayıcısı: durduruldu", 0); };
    private final Runnable tick = new Runnable() {
        @Override public void run() { progress(); handler.postDelayed(this, 500); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Küçük pencerede kalmış eski oynatıcı varsa kapat.
        PlayerActivity old = current.get();
        if (old != null && old != this) old.finish();
        current = new WeakReference<>(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        if (state != null) {
            position = state.getLong("position"); speed = state.getFloat("speed", 1f); resize = state.getInt("resize");
        }
        build();
        setContentView(root);
        layoutForOrientation();
    }

    // ---------- Görünüm ----------
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private static FrameLayout.LayoutParams at(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }
    private ImageView button(int res, String description, int size, int pad, Runnable click) {
        ImageView i = new ImageView(this); i.setImageResource(res); i.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        i.setPadding(dp(pad), dp(pad), dp(pad), dp(pad)); i.setContentDescription(description);
        GradientDrawable mask = new GradientDrawable(); mask.setShape(GradientDrawable.OVAL); mask.setColor(Color.WHITE);
        i.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, mask));
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        i.setOnClickListener(v -> { click.run(); keepControls(); });
        return i;
    }
    private TextView pill(String s, boolean filled, Runnable click) {
        TextView t = text(s, 15, filled ? 0xFF111113 : Color.WHITE); t.setGravity(Gravity.CENTER);
        t.setPadding(dp(20), dp(11), dp(20), dp(11)); t.setBackground(BaseActivity.round(filled ? Color.WHITE : 0x22FFFFFF, dp(22)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.topMargin = dp(10); t.setLayoutParams(p);
        t.setOnClickListener(v -> click.run());
        return t;
    }
    private View tool(int res, String name, Runnable click) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER); l.setPadding(dp(8), dp(7), dp(8), dp(7));
        ImageView i = new ImageView(this); i.setImageResource(res); i.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        l.addView(i, new LinearLayout.LayoutParams(dp(21), dp(21)));
        TextView t = text(name, 11, Color.WHITE); t.setSingleLine(true); l.addView(t);
        l.setOnClickListener(v -> { click.run(); keepControls(); });
        return l;
    }
    private LinearLayout meter(int res) {
        LinearLayout m = new LinearLayout(this); m.setOrientation(LinearLayout.VERTICAL); m.setGravity(Gravity.CENTER_HORIZONTAL);
        m.setPadding(0, dp(10), 0, dp(10)); m.setBackground(BaseActivity.round(0xAA000000, dp(20)));
        ImageView i = new ImageView(this); i.setImageResource(res); i.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        m.addView(i, new LinearLayout.LayoutParams(dp(20), dp(20)));
        FrameLayout track = new FrameLayout(this); track.setBackground(BaseActivity.round(0x44FFFFFF, dp(3)));
        View fill = new View(this); fill.setBackground(BaseActivity.round(Color.WHITE, dp(3)));
        track.addView(fill, at(-1, 0, Gravity.BOTTOM));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(5), 0, 1); p.topMargin = dp(8);
        m.addView(track, p);
        m.setVisibility(View.GONE);
        return m;
    }

    private void build() {
        root = new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        view = new PlayerView(this); view.setUseController(false); view.setResizeMode(RESIZE_MODES[resize]);
        root.addView(view, at(-1, -1, Gravity.CENTER));

        View touch = new View(this);
        touch.setOnTouchListener(new Gestures());
        root.addView(touch, at(-1, -1, Gravity.CENTER));

        controls = new FrameLayout(this);
        View topShade = new View(this), bottomShade = new View(this);
        topShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xCC000000, 0}));
        bottomShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xDD000000, 0}));
        controls.addView(topShade, at(-1, dp(100), Gravity.TOP));
        controls.addView(bottomShade, at(-1, dp(160), Gravity.BOTTOM));

        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(dp(6), dp(8), dp(6), 0);
        top.addView(button(R.drawable.pl_back, "Geri", 44, 10, this::finish));
        LinearLayout names = new LinearLayout(this); names.setOrientation(LinearLayout.VERTICAL); names.setPadding(dp(6), 0, dp(6), 0);
        String name = getIntent().getStringExtra("title");
        TextView title = text(name == null || name.isEmpty() ? "Video" : name, 15, Color.WHITE);
        title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END); title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        subtitle = text("", 12, 0xFFC9C9CF);
        names.addView(title); names.addView(subtitle);
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(button(R.drawable.pl_unlock, "Ekranı kilitle", 44, 10, () -> lock(true)));
        top.addView(button(R.drawable.pl_pip, "Küçük pencere", 44, 10, this::enterSmallWindow));
        top.addView(button(R.drawable.pl_more, "Diğer", 44, 10, this::showMore));
        controls.addView(top, at(-1, -2, Gravity.TOP));

        LinearLayout middle = new LinearLayout(this); middle.setGravity(Gravity.CENTER);
        rewind = button(R.drawable.pl_rew, "10 saniye geri", 56, 9, () -> jump(-10000));
        playButton = button(R.drawable.pl_pause, "Oynat veya duraklat", 72, 19, this::togglePlay);
        playButton.setBackground(BaseActivity.round(Color.WHITE, dp(36)));
        playButton.setImageTintList(ColorStateList.valueOf(0xFF111113));
        forward = button(R.drawable.pl_fwd, "10 saniye ileri", 56, 9, () -> jump(10000));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(dp(72), dp(72)); gap.setMargins(dp(30), 0, dp(30), 0);
        middle.addView(rewind); middle.addView(playButton, gap); middle.addView(forward);
        controls.addView(middle, at(-2, -2, Gravity.CENTER));

        LinearLayout bottom = new LinearLayout(this); bottom.setOrientation(LinearLayout.VERTICAL); bottom.setPadding(dp(6), 0, dp(6), dp(6));
        LinearLayout times = new LinearLayout(this); times.setGravity(Gravity.CENTER_VERTICAL); times.setPadding(dp(10), 0, 0, 0);
        time = text("0:00", 13, Color.WHITE);
        liveBadge = text("CANLI", 11, 0xFF111113); liveBadge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        liveBadge.setPadding(dp(8), dp(2), dp(8), dp(2)); liveBadge.setBackground(BaseActivity.round(Color.WHITE, dp(6)));
        liveBadge.setOnClickListener(v -> { if (player != null) { player.seekToDefaultPosition(); player.play(); } });
        times.addView(time); times.addView(liveBadge); liveBadge.setVisibility(View.GONE);
        times.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        fullButton = button(R.drawable.pl_full, "Tam ekran", 44, 11, this::toggleFullscreen);
        times.addView(fullButton);
        bottom.addView(times);
        seek = new SeekBar(this); seek.setMax(1000);
        seek.setProgressTintList(ColorStateList.valueOf(Color.WHITE)); seek.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        seek.setSecondaryProgressTintList(ColorStateList.valueOf(0xAAFFFFFF)); seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x66FFFFFF));
        seek.setPadding(dp(14), dp(6), dp(14), dp(6)); seek.setContentDescription("İlerleme");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user && player != null && player.getDuration() > 0) time.setText(clock(player.getDuration() * p / 1000) + " / " + clock(player.getDuration()));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { seeking = true; handler.removeCallbacks(hide); }
            @Override public void onStopTrackingTouch(SeekBar s) {
                seeking = false;
                if (player != null && player.getDuration() > 0) player.seekTo(player.getDuration() * s.getProgress() / 1000);
                keepControls();
            }
        });
        bottom.addView(seek, new LinearLayout.LayoutParams(-1, -2));
        tools = new LinearLayout(this); tools.setGravity(Gravity.CENTER);
        tools.addView(tool(R.drawable.pl_speed, "Hız", this::showSpeed));
        tools.addView(tool(R.drawable.pl_quality, "Kalite", this::showQuality));
        tools.addView(tool(R.drawable.pl_sub, "Ses/Altyazı", this::showTracks));
        tools.addView(tool(R.drawable.pl_ratio, "Görüntü", this::showResize));
        bottom.addView(tools);
        controls.addView(bottom, at(-1, -2, Gravity.BOTTOM));
        root.addView(controls, at(-1, -1, Gravity.CENTER));

        spinner = new ProgressBar(this); spinner.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
        spinner.setVisibility(View.GONE);
        root.addView(spinner, at(dp(50), dp(50), Gravity.CENTER));
        meterLeft = meter(R.drawable.pl_sun); meterRight = meter(R.drawable.pl_vol);
        meterLeftFill = ((FrameLayout) meterLeft.getChildAt(1)).getChildAt(0);
        meterRightFill = ((FrameLayout) meterRight.getChildAt(1)).getChildAt(0);
        FrameLayout.LayoutParams l = at(dp(40), dp(170), Gravity.CENTER_VERTICAL | Gravity.LEFT); l.leftMargin = dp(18);
        FrameLayout.LayoutParams r = at(dp(40), dp(170), Gravity.CENTER_VERTICAL | Gravity.RIGHT); r.rightMargin = dp(18);
        root.addView(meterLeft, l); root.addView(meterRight, r);

        unlock = new ImageView(this); unlock.setImageResource(R.drawable.pl_lock); unlock.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        unlock.setPadding(dp(11), dp(11), dp(11), dp(11)); unlock.setBackground(BaseActivity.round(0xBB000000, dp(24)));
        unlock.setContentDescription("Kilidi aç"); unlock.setOnClickListener(v -> lock(false)); unlock.setVisibility(View.GONE);
        FrameLayout.LayoutParams u = at(dp(48), dp(48), Gravity.CENTER_VERTICAL | Gravity.LEFT); u.leftMargin = dp(18);
        root.addView(unlock, u);

        problem = new LinearLayout(this); problem.setOrientation(LinearLayout.VERTICAL); problem.setGravity(Gravity.CENTER);
        problem.setBackgroundColor(0xE6000000); problem.setClickable(true); problem.setVisibility(View.GONE);
        root.addView(problem, at(-1, -1, Gravity.CENTER));

        sheetHolder = new FrameLayout(this); sheetHolder.setVisibility(View.GONE);
        sheetHolder.setOnClickListener(v -> closeSheet());
        root.addView(sheetHolder, at(-1, -1, Gravity.CENTER));

        toast = text("", 14, Color.WHITE); toast.setPadding(dp(18), dp(10), dp(18), dp(10)); toast.setGravity(Gravity.CENTER);
        toast.setBackground(BaseActivity.round(0xBB000000, dp(20))); toast.setVisibility(View.GONE);
        root.addView(toast, at(-2, -2, Gravity.CENTER));
        label();
    }

    private boolean landscape() { return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }
    private void layoutForOrientation() {
        boolean wide = landscape();
        for (int i = 0; i < tools.getChildCount(); i++) {
            LinearLayout t = (LinearLayout) tools.getChildAt(i);
            t.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            View name = t.getChildAt(1);
            name.setPadding(wide ? dp(6) : 0, wide ? 0 : dp(3), 0, 0);
            t.setLayoutParams(new LinearLayout.LayoutParams(wide ? -2 : 0, -2, wide ? 0 : 1));
            if (wide) ((LinearLayout.LayoutParams) t.getLayoutParams()).setMargins(dp(8), 0, dp(8), 0);
        }
        fullButton.setImageResource(wide ? R.drawable.pl_exit : R.drawable.pl_full);
        fullButton.setContentDescription(wide ? "Tam ekrandan çık" : "Tam ekran");
    }
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        closeSheet();
        layoutForOrientation();
    }
    private void toggleFullscreen() {
        setRequestedOrientation(landscape() ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private void showControls(boolean show) {
        handler.removeCallbacks(hide);
        controls.setVisibility(show && !locked ? View.VISIBLE : View.GONE);
        if (show) keepControls();
    }
    /** Oynatma sürerken kontroller bir süre sonra gizlenir. */
    private void keepControls() {
        handler.removeCallbacks(hide);
        if (player != null && player.isPlaying() && !seeking && sheetHolder.getVisibility() != View.VISIBLE) handler.postDelayed(hide, HIDE_AFTER);
    }
    private void flash(String message, long duration) {
        handler.removeCallbacks(hideToast);
        toast.setText(message); toast.setVisibility(View.VISIBLE);
        handler.postDelayed(hideToast, duration > 0 ? duration : 1500);
    }
    private void lock(boolean on) {
        locked = on;
        closeSheet();
        if (on) { showControls(false); showUnlock(); flash("Ekran kilitli", 0); }
        else { unlock.setVisibility(View.GONE); showControls(true); }
    }
    private void showUnlock() {
        handler.removeCallbacks(hideUnlock);
        unlock.setVisibility(View.VISIBLE);
        handler.postDelayed(hideUnlock, 3000);
    }

    // ---------- Oynatma denetimi ----------
    private static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
            : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
    private static String speedName(float s) { return (s == Math.round(s) ? String.valueOf(Math.round(s)) : String.valueOf(s)) + "x"; }
    private void label() { subtitle.setText(quality + " • " + speedName(speed)); }
    private boolean live() { return player != null && player.isCurrentMediaItemLive(); }
    private boolean canSeek() { return player != null && !live() && player.isCurrentMediaItemSeekable() && player.getDuration() > 0; }
    private void progress() {
        if (player == null) return;
        boolean live = live();
        liveBadge.setVisibility(live ? View.VISIBLE : View.GONE);
        time.setVisibility(live ? View.GONE : View.VISIBLE);
        rewind.setVisibility(live ? View.INVISIBLE : View.VISIBLE);
        forward.setVisibility(live ? View.INVISIBLE : View.VISIBLE);
        seek.setEnabled(canSeek());
        if (live) { seek.setProgress(1000); return; }
        long duration = player.getDuration();
        if (seeking) return;
        time.setText(clock(player.getCurrentPosition()) + (duration > 0 ? " / " + clock(duration) : ""));
        seek.setProgress(duration > 0 ? (int) (player.getCurrentPosition() * 1000 / duration) : 0);
        seek.setSecondaryProgress(duration > 0 ? (int) (player.getBufferedPosition() * 1000 / duration) : 0);
    }
    private void updatePlayButton() {
        if (player == null) return;
        boolean playing = player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED;
        playButton.setImageResource(playing ? R.drawable.pl_pause : R.drawable.pl_play);
        boolean buffering = player.getPlaybackState() == Player.STATE_BUFFERING;
        spinner.setVisibility(buffering ? View.VISIBLE : View.GONE);
        playButton.setVisibility(buffering ? View.INVISIBLE : View.VISIBLE);
    }
    private void togglePlay() {
        if (player == null) return;
        if (player.getPlaybackState() == Player.STATE_ENDED) { player.seekTo(0); player.play(); }
        else if (player.getPlayWhenReady()) player.pause();
        else player.play();
        wantsPlay = player.getPlayWhenReady();
    }
    private void jump(long by) {
        if (!canSeek()) return;
        player.seekTo(Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + by)));
        flash(by > 0 ? "+10 sn" : "−10 sn", 700);
        progress();
    }

    // ---------- Hareketler ----------
    private final class Gestures implements View.OnTouchListener {
        private static final int NONE = 0, SEEK = 1, LIGHT = 2, SOUND = 3, IGNORE = 4;
        private int mode = NONE;
        private float startX, startY, startValue;
        private long seekStart, seekTarget;
        private boolean boosting;
        private final GestureDetector detector = new GestureDetector(PlayerActivity.this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (locked) showUnlock(); else showControls(controls.getVisibility() != View.VISIBLE);
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (!locked) jump(e.getX() > root.getWidth() / 2f ? 10000 : -10000);
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                if (locked || mode != NONE || player == null || !player.isPlaying() || live()) return;
                boosting = true; player.setPlaybackSpeed(2f);
                handler.removeCallbacks(hideToast); toast.setText("2x hız"); toast.setVisibility(View.VISIBLE);
            }
        });
        @Override public boolean onTouch(View v, MotionEvent e) {
            detector.onTouchEvent(e);
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                startX = e.getX(); startY = e.getY(); mode = NONE;
                // Ekran kenarları telefonun kendi hareketlerine bırakılır.
                if (startY < dp(36) || startY > v.getHeight() - dp(36) || startX < dp(24) || startX > v.getWidth() - dp(24)) mode = IGNORE;
            } else if (action == MotionEvent.ACTION_MOVE && !locked && !boosting && player != null && e.getPointerCount() == 1) {
                float dx = e.getX() - startX, dy = e.getY() - startY;
                if (mode == NONE && Math.max(Math.abs(dx), Math.abs(dy)) > dp(18)) begin(v, dx, dy);
                if (mode == SEEK) {
                    // Ekran genişliği kadar kaydırma 90 saniyeye karşılık gelir.
                    seekTarget = Math.max(0, Math.min(player.getDuration(), seekStart + (long) (dx / v.getWidth() * 90000)));
                    long moved = seekTarget - seekStart;
                    handler.removeCallbacks(hideToast);
                    toast.setText((moved >= 0 ? "+" : "−") + clock(Math.abs(moved)) + "  →  " + clock(seekTarget)); toast.setVisibility(View.VISIBLE);
                } else if (mode == LIGHT || mode == SOUND) {
                    float value = Math.max(0, Math.min(1, startValue - dy / (v.getHeight() * 0.7f)));
                    if (mode == LIGHT) {
                        WindowManager.LayoutParams p = getWindow().getAttributes();
                        p.screenBrightness = Math.max(0.01f, value); getWindow().setAttributes(p);
                        level(meterLeft, meterLeftFill, value);
                    } else {
                        AudioManager a = (AudioManager) getSystemService(AUDIO_SERVICE);
                        a.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(value * a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0);
                        level(meterRight, meterRightFill, value);
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (boosting && player != null) player.setPlaybackSpeed(speed);
                if (mode == SEEK && action == MotionEvent.ACTION_UP && player != null) player.seekTo(seekTarget);
                if (boosting || mode == SEEK) toast.setVisibility(View.GONE);
                boosting = false; mode = NONE;
                meterLeft.setVisibility(View.GONE); meterRight.setVisibility(View.GONE);
            }
            return true;
        }
        private void begin(View v, float dx, float dy) {
            if (Math.abs(dx) > Math.abs(dy)) {
                if (!canSeek()) { mode = IGNORE; return; }
                mode = SEEK; seekStart = seekTarget = player.getCurrentPosition();
            } else if (startX < v.getWidth() / 2f) {
                mode = LIGHT;
                float now = getWindow().getAttributes().screenBrightness;
                if (now < 0) now = android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
                startValue = Math.max(0, Math.min(1, now));
            } else {
                mode = SOUND;
                AudioManager a = (AudioManager) getSystemService(AUDIO_SERVICE);
                startValue = a.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) Math.max(1, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            }
        }
        private void level(View meter, View fill, float value) {
            meter.setVisibility(View.VISIBLE);
            ViewGroup.LayoutParams p = fill.getLayoutParams();
            p.height = Math.round(((View) fill.getParent()).getHeight() * value);
            fill.setLayoutParams(p);
            // İlk görünüşte yükseklik henüz ölçülmemiş olabilir.
            if (((View) fill.getParent()).getHeight() == 0) fill.post(() -> { if (meter.getVisibility() == View.VISIBLE) level(meter, fill, value); });
        }
    }

    // ---------- Menüler ----------
    private static final class Option {
        final String name; final boolean chosen; final Runnable pick;
        Option(String name, boolean chosen, Runnable pick) { this.name = name; this.chosen = chosen; this.pick = pick; }
    }
    private void openSheet(String title, List<Option> options) {
        sheetHolder.removeAllViews();
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(8), dp(10), dp(8), dp(8)); box.setClickable(true);
        box.setBackground(BaseActivity.round(0xF51C1C1F, dp(22)));
        TextView head = text(title, 16, Color.WHITE); head.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.setPadding(dp(12), dp(2), dp(12), dp(8)); box.addView(head);
        LinearLayout rows = new LinearLayout(this); rows.setOrientation(LinearLayout.VERTICAL);
        for (Option o : options) {
            TextView row = text(o.name + (o.chosen ? "   ✓" : ""), 15, o.chosen ? 0xFF111113 : Color.WHITE);
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            if (o.chosen) row.setBackground(BaseActivity.round(Color.WHITE, dp(13)));
            row.setOnClickListener(v -> { closeSheet(); o.pick.run(); });
            rows.addView(row);
        }
        ScrollView scroll = new ScrollView(this); scroll.addView(rows);
        box.addView(scroll);
        boolean wide = landscape();
        int maxHeight = (int) (root.getHeight() * (wide ? 0.94f : 0.7f));
        int width = wide ? dp(300) : root.getWidth() - dp(16);
        box.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        FrameLayout.LayoutParams p = at(width, box.getMeasuredHeight() > maxHeight ? maxHeight : -2,
            wide ? Gravity.RIGHT | Gravity.CENTER_VERTICAL : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.setMargins(dp(8), dp(8), dp(8), dp(8));
        sheetHolder.addView(box, p);
        sheetHolder.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hide);
    }
    private void closeSheet() {
        if (sheetHolder.getVisibility() != View.VISIBLE) return;
        sheetHolder.setVisibility(View.GONE); sheetHolder.removeAllViews();
        keepControls();
    }
    private void showSpeed() {
        if (live()) { flash("Canlı yayında hız değiştirilemez", 0); return; }
        List<Option> o = new ArrayList<>();
        for (float s : SPEEDS) o.add(new Option(speedName(s), s == speed, () -> {
            speed = s; if (player != null) player.setPlaybackSpeed(s); label();
        }));
        openSheet("Hız", o);
    }
    private void showResize() {
        List<Option> o = new ArrayList<>();
        for (int i = 0; i < RESIZE.length; i++) {
            final int n = i;
            o.add(new Option(RESIZE[i], i == resize, () -> { resize = n; view.setResizeMode(RESIZE_MODES[n]); }));
        }
        openSheet("Görüntü", o);
    }
    private boolean overridden(Tracks.Group g, int index) {
        TrackSelectionOverride o = player.getTrackSelectionParameters().overrides.get(g.getMediaTrackGroup());
        return o != null && o.trackIndices.contains(index);
    }
    private void choose(int type, Tracks.Group g, int index) {
        if (player == null) return;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setTrackTypeDisabled(type, false).setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), index)).build());
    }
    private void showQuality() {
        if (player == null) return;
        // Her yükseklik için en yüksek bit hızlı seçenek.
        TreeMap<Integer, Tracks.Group> groups = new TreeMap<>(Collections.reverseOrder());
        Map<Integer, Integer> indices = new HashMap<>(), rates = new HashMap<>();
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_VIDEO) continue;
            for (int i = 0; i < g.length; i++) {
                Format f = g.getTrackFormat(i);
                if (!g.isTrackSupported(i) || f.height <= 0) continue;
                if (rates.containsKey(f.height) && rates.get(f.height) >= f.bitrate) continue;
                groups.put(f.height, g); indices.put(f.height, i); rates.put(f.height, f.bitrate);
            }
        }
        List<Option> o = new ArrayList<>();
        boolean automatic = quality.equals("Otomatik");
        o.add(new Option("Otomatik", automatic, () -> {
            if (player == null) return;
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build());
            quality = "Otomatik"; label();
        }));
        for (int height : groups.keySet()) o.add(new Option(height + "p", quality.equals(height + "p"), () -> {
            choose(C.TRACK_TYPE_VIDEO, groups.get(height), indices.get(height)); quality = height + "p"; label();
        }));
        openSheet("Kalite", o);
    }
    private static String trackName(Format f, String fallback) {
        if (f.label != null && !f.label.isEmpty()) return f.label;
        if (f.language != null && !f.language.equals("und")) {
            String n = Locale.forLanguageTag(f.language).getDisplayLanguage(new Locale("tr"));
            if (!n.isEmpty()) return n;
        }
        return fallback;
    }
    private void showTracks() {
        if (player == null) return;
        List<Option> sound = new ArrayList<>(), text = new ArrayList<>();
        boolean textOff = player.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT), anyText = false;
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            int type = g.getType();
            if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_TEXT) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                final int index = i;
                boolean on = g.isTrackSelected(i) || overridden(g, i);
                if (type == C.TRACK_TYPE_AUDIO)
                    sound.add(new Option("Ses: " + trackName(g.getTrackFormat(i), String.valueOf(sound.size() + 1)), on, () -> choose(C.TRACK_TYPE_AUDIO, g, index)));
                else {
                    anyText |= on && !textOff;
                    text.add(new Option("Altyazı: " + trackName(g.getTrackFormat(i), String.valueOf(text.size() + 1)), on && !textOff,
                        () -> choose(C.TRACK_TYPE_TEXT, g, index)));
                }
            }
        }
        List<Option> o = new ArrayList<>(sound);
        if (text.isEmpty()) o.add(new Option("Bu videoda altyazı yok", false, () -> {}));
        else {
            o.add(new Option("Altyazı: Kapalı", !anyText, () -> {
                if (player != null) player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
            }));
            o.addAll(text);
        }
        openSheet("Ses ve altyazı", o);
    }
    private void showMore() {
        List<Option> o = new ArrayList<>();
        o.add(new Option("Başka uygulamada aç", false, this::openOutside));
        o.add(new Option("Uyku zamanlayıcısı" + (sleepMinutes > 0 ? " (" + sleepMinutes + " dk)" : ""), false, this::showSleep));
        o.add(new Option("Bağlantıyı kopyala", false, () -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Video", getIntent().getStringExtra("url")));
            flash("Bağlantı kopyalandı", 0);
        }));
        openSheet("Diğer", o);
    }
    private void showSleep() {
        List<Option> o = new ArrayList<>();
        for (int minutes : new int[]{0, 15, 30, 60}) o.add(new Option(minutes == 0 ? "Kapalı" : minutes + " dakika", minutes == sleepMinutes, () -> {
            sleepMinutes = minutes; handler.removeCallbacks(sleep);
            if (minutes > 0) handler.postDelayed(sleep, minutes * 60000L);
        }));
        openSheet("Uyku zamanlayıcısı", o);
    }

    // ---------- Küçük pencere ----------
    private boolean inSmallWindow() { return Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode(); }
    private void enterSmallWindow() {
        if (getIntent().getBooleanExtra("locked", false)) { flash("Parolalı tarayıcıda küçük pencere kapalı", 2200); return; }
        if (Build.VERSION.SDK_INT < 26 || !getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            flash("Bu telefon küçük pencereyi desteklemiyor", 2200); return;
        }
        Rational ratio = new Rational(16, 9);
        VideoSize s = player == null ? VideoSize.UNKNOWN : player.getVideoSize();
        if (s.width > 0 && s.height > 0) {
            float r = s.width / (float) s.height;
            if (r > 0.45f && r < 2.35f) ratio = new Rational(s.width, s.height);
        }
        try {
            if (!enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(ratio).build()))
                flash("Küçük pencere açılamadı. Uygulama iznini kontrol et.", 2500);
        } catch (IllegalStateException e) { flash("Küçük pencere açılamadı", 0); }
    }
    @Override public void onPictureInPictureModeChanged(boolean small, Configuration c) {
        super.onPictureInPictureModeChanged(small, c);
        if (small) {
            closeSheet(); showControls(false); toast.setVisibility(View.GONE); unlock.setVisibility(View.GONE);
        } else {
            // Küçük pencere çarpıdan kapatıldıysa oynatıcı görünür hale dönmez.
            handler.postDelayed(() -> { if (!started) finish(); else showControls(true); }, 400);
        }
    }

    // ---------- Oynatıcı ----------
    private CookieManager cookies() {
        BrowserActivity browser = BrowserActivity.OPEN.get(getIntent().getStringExtra("browser"));
        return browser == null ? null : browser.cookies(getIntent().getBooleanExtra("incognito", false));
    }
    private void start() {
        String url = getIntent().getStringExtra("url"), type = getIntent().getStringExtra("type");
        String referer = getIntent().getStringExtra("referer"), agent = getIntent().getStringExtra("agent");
        CookieManager jar = cookies();
        // Çerezler her istekte ve yönlendirmede yalnızca ait oldukları adrese eklenir.
        OkHttpClient client = new OkHttpClient.Builder().addNetworkInterceptor(chain -> {
            Request.Builder r = chain.request().newBuilder().removeHeader("Cookie");
            String c = jar == null ? null : jar.getCookie(chain.request().url().toString());
            if (c != null) r.header("Cookie", c);
            return chain.proceed(r.build());
        }).build();
        OkHttpDataSource.Factory source = new OkHttpDataSource.Factory(client);
        Map<String, String> headers = new HashMap<>();
        if (referer != null) headers.put("Referer", referer);
        source.setDefaultRequestProperties(headers);
        if (agent != null) source.setUserAgent(agent);
        player = new ExoPlayer.Builder(this).setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(source)).build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.setHandleAudioBecomingNoisy(true);
        if (selection != null) player.setTrackSelectionParameters(selection);
        player.setPlaybackSpeed(speed);
        player.addListener(new Player.Listener() {
            @Override public void onEvents(Player p, Player.Events events) {
                if (player == null) return;
                updatePlayButton();
                if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                    if (player.isPlaying()) keepControls(); else handler.removeCallbacks(hide);
                }
            }
            @Override public void onPlayerError(PlaybackException e) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player.seekToDefaultPosition(); player.prepare(); return; }
                showProblem(e.getErrorCodeName());
            }
        });
        MediaItem.Builder item = new MediaItem.Builder().setUri(url);
        if ("M3U8".equals(type)) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if ("MPD".equals(type)) item.setMimeType(MimeTypes.APPLICATION_MPD);
        view.setPlayer(player);
        player.setMediaItem(item.build(), position > 0 ? position : C.TIME_UNSET);
        player.setPlayWhenReady(wantsPlay);
        player.prepare();
        updatePlayButton();
    }
    private void showProblem(String code) {
        closeSheet(); locked = false; unlock.setVisibility(View.GONE); showControls(false); spinner.setVisibility(View.GONE);
        problem.removeAllViews();
        TextView head = text("Video oynatılamadı", 18, Color.WHITE); head.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        TextView why = text("Bağlantının süresi dolmuş veya biçim desteklenmiyor olabilir.\n(" + code + ")", 13, 0xFFC9C9CF);
        why.setGravity(Gravity.CENTER); why.setPadding(dp(30), dp(8), dp(30), dp(6));
        problem.addView(head); problem.addView(why);
        problem.addView(pill("Yeniden dene", true, () -> { problem.setVisibility(View.GONE); if (player != null) { player.prepare(); player.play(); } showControls(true); }));
        problem.addView(pill("Başka uygulamada aç", false, this::openOutside));
        problem.addView(pill("Kapat", false, this::finish));
        problem.setVisibility(View.VISIBLE);
    }
    private void openOutside() {
        String type = getIntent().getStringExtra("type");
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(getIntent().getStringExtra("url")),
            "M3U8".equals(type) ? "application/x-mpegURL" : "MPD".equals(type) ? "application/dash+xml" : "video/*");
        try { startActivity(Intent.createChooser(i, "Oynatıcı seç")); }
        catch (ActivityNotFoundException e) { flash("Video oynatıcı bulunamadı", 0); }
    }

    // ---------- Yaşam döngüsü ----------
    @SuppressWarnings("deprecation")
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (sheetHolder.getVisibility() == View.VISIBLE) closeSheet();
        else if (locked) { showUnlock(); flash("Ekran kilitli", 0); }
        else super.onBackPressed();
    }
    @Override protected void onStart() {
        super.onStart();
        started = true;
        problem.setVisibility(View.GONE);
        start();
        handler.post(tick);
        showControls(!inSmallWindow());
    }
    @Override protected void onStop() {
        started = false;
        handler.removeCallbacks(tick);
        if (player != null) {
            position = player.isCurrentMediaItemLive() ? 0 : player.getCurrentPosition();
            wantsPlay = player.getPlayWhenReady();
            selection = player.getTrackSelectionParameters();
            view.setPlayer(null); player.release(); player = null;
        }
        if (!isFinishing() && !isChangingConfigurations() && getIntent().getBooleanExtra("locked", false)) { setResult(LEFT); finish(); }
        super.onStop();
    }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("position", player != null && !player.isCurrentMediaItemLive() ? player.getCurrentPosition() : position);
        out.putFloat("speed", speed); out.putInt("resize", resize);
    }
}
