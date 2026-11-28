package com.darkness.sparkybrowser;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.webkit.CookieManager;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import java.util.HashMap;
import java.util.Map;
import okhttp3.OkHttpClient;
import okhttp3.Request;

/** Sparky Player: HLS, DASH ve düz video/ses oynatır. */
@SuppressLint("UnsafeOptInUsageError")
public class PlayerActivity extends Activity {
    /** Parolalı tarayıcıda kullanıcı oynatıcıdayken uygulamadan ayrıldı. */
    static final int LEFT = RESULT_FIRST_USER;
    private ExoPlayer player;
    private PlayerView view;
    private LinearLayout problem;
    private TextView problemText;
    private long position;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (state != null) position = state.getLong("position");
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        view = new PlayerView(this);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        view.setShowNextButton(false); view.setShowPreviousButton(false);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.addView(button("Kapat", v -> finish()));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        top.addView(button("Sığdır / Doldur", v -> view.setResizeMode(view.getResizeMode() == AspectRatioFrameLayout.RESIZE_MODE_FIT
            ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM : AspectRatioFrameLayout.RESIZE_MODE_FIT)));
        top.addView(button("Döndür", v -> setRequestedOrientation(getResources().getConfiguration().orientation == 2
            ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)));
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener) top::setVisibility);

        problem = new LinearLayout(this); problem.setOrientation(LinearLayout.VERTICAL); problem.setGravity(Gravity.CENTER);
        problemText = new TextView(this); problemText.setTextColor(Color.WHITE); problemText.setGravity(Gravity.CENTER);
        problemText.setPadding(48, 24, 48, 32);
        problem.addView(problemText);
        problem.addView(button("Yeniden dene", v -> { problem.setVisibility(View.GONE); if (player != null) { player.prepare(); player.play(); } }));
        problem.addView(button("Başka bir uygulamada aç", v -> openOutside()));
        problem.setVisibility(View.GONE);
        root.addView(problem, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        setContentView(root);
    }
    private TextView button(String text, View.OnClickListener click) {
        float d = getResources().getDisplayMetrics().density;
        TextView t = new TextView(this); t.setText(text); t.setTextColor(Color.WHITE); t.setTextSize(14);
        t.setPadding((int) (14 * d), (int) (9 * d), (int) (14 * d), (int) (9 * d));
        t.setBackground(BaseActivity.round(0x99222226, (int) (20 * d)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.setMargins((int) (6 * d), (int) (10 * d), (int) (6 * d), 0);
        t.setLayoutParams(p); t.setOnClickListener(click);
        return t;
    }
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
        player = new ExoPlayer.Builder(this).setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(source))
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.setHandleAudioBecomingNoisy(true);
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(PlaybackException e) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player.seekToDefaultPosition(); player.prepare(); return; }
                problemText.setText("Video oynatılamadı\n(" + e.getErrorCodeName() + ")");
                problem.setVisibility(View.VISIBLE);
            }
        });
        MediaItem.Builder item = new MediaItem.Builder().setUri(url);
        if ("M3U8".equals(type)) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if ("MPD".equals(type)) item.setMimeType(MimeTypes.APPLICATION_MPD);
        view.setPlayer(player);
        player.setMediaItem(item.build(), position > 0 ? position : C.TIME_UNSET);
        player.prepare();
        player.play();
    }
    private void openOutside() {
        String type = getIntent().getStringExtra("type");
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(getIntent().getStringExtra("url")),
            "M3U8".equals(type) ? "application/x-mpegURL" : "MPD".equals(type) ? "application/dash+xml" : "video/*");
        try { startActivity(Intent.createChooser(i, "Oynatıcı seç")); }
        catch (android.content.ActivityNotFoundException e) { Toast.makeText(this, "Video oynatıcı bulunamadı", Toast.LENGTH_SHORT).show(); }
    }
    @SuppressWarnings("deprecation")
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    @Override protected void onStart() { super.onStart(); start(); }
    @Override protected void onStop() {
        if (player != null) {
            position = player.isCurrentMediaItemLive() ? 0 : player.getCurrentPosition();
            view.setPlayer(null); player.release(); player = null;
        }
        if (!isFinishing() && !isChangingConfigurations() && getIntent().getBooleanExtra("locked", false)) { setResult(LEFT); finish(); }
        super.onStop();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("position", player != null && !player.isCurrentMediaItemLive() ? player.getCurrentPosition() : position);
    }
}
