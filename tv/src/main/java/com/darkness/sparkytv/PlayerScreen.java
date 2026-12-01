package com.darkness.sparkytv;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import java.util.*;

/** Kumandayla yönetilen oynatma ekranı. */
@SuppressLint("UnsafeOptInUsageError")
final class PlayerScreen {
    static final String[] RESIZE = {"Sığdır", "Yakınlaştır", "Doldur"};
    private static final int[] RESIZE_MODES = {AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL};
    static final int[] QUALITIES = {0, 1080, 720, 480};
    static final String[] LANGUAGES = {"", "tr", "en"};
    static final String[] LANGUAGE_NAMES = {"Yayının varsayılanı", "Türkçe", "İngilizce"};
    private static final int[] SLEEP = {0, 30, 60, 90};
    private static final long HIDE_AFTER = 7000;

    private final MainActivity activity;
    private final Library library;
    private final Handler handler = new Handler(Looper.getMainLooper());
    final FrameLayout root;
    private final PlayerView view;
    private final ProgressBar spinner;
    private final LinearLayout info, panel, problem, progressRow;
    private final LinearLayout leftGroup, centerGroup, rightGroup;
    private final ProgressBar progress;
    private final TextView elapsed, total;
    private final TextView number, title, detail, live, panelTitle, problemText, digitsView;
    private final Ui.Control backButton, playButton, forwardButton, favoriteButton;
    private final TextView retryButton;
    private final ListView panelList;

    private ExoPlayer player;
    private int level = 100;
    private boolean silenced;
    private List<Library.Item> queue = new ArrayList<>();
    private int index, retries, sleep;
    private boolean forcedHls, wantsPlay = true;
    private String panelKind, digits = "";
    private long resumeAt;
    /** Oynatıcıda yüklü olan adres; konum bunun adına kaydedilir. */
    private String loadedUrl;
    private int ticks;

    private final Runnable hide = () -> showInfo(false);
    private final Runnable retry = () -> start(false);
    private final Runnable jumpToDigits = () -> {
        int n = digits.isEmpty() ? 0 : Integer.parseInt(digits);
        digits = "";
        digitsViewVisible(false);
        if (n >= 1 && n <= queue.size()) open(n - 1);
    };
    private final Runnable sleepNow = () -> { sleep = 0; wantsPlay = false; if (player != null) player.pause(); showInfo(true); };
    private final Runnable continueResume = () -> { if ("resume".equals(panelKind)) { closePanel(); showInfo(true); } };
    private final Runnable tick = new Runnable() {
        @Override public void run() { describe(); if (++ticks % 10 == 0) remember(); handler.postDelayed(this, 1000); }
    };

    PlayerScreen(MainActivity activity, Library library) {
        this.activity = activity;
        this.library = library;
        root = new FrameLayout(activity); root.setBackgroundColor(Color.BLACK);
        view = new PlayerView(activity); view.setUseController(false);
        view.setFocusable(false); view.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        // Odak boşta kalmasın diye görünmez tutucu; telefonda dokunmayı da karşılar.
        View catcher = new View(activity);
        catcher.setFocusable(true); catcher.setId(View.generateViewId());
        catcher.setOnClickListener(v -> tapped());
        root.addView(catcher, new FrameLayout.LayoutParams(-1, -1));
        spinner = new ProgressBar(activity);
        root.addView(spinner, new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER));

        info = column();
        info.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xF2000000, 0xCC000000, 0}));
        info.setPadding(dp(38), dp(50), dp(38), dp(12));
        LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL);
        number = Ui.bold(activity, "", 34); number.setPadding(0, 0, dp(16), 0); head.addView(number);
        LinearLayout names = column();
        title = Ui.line(Ui.bold(activity, "", 24)); detail = Ui.line(Ui.text(activity, "", 15, Ui.DIM));
        names.addView(title); names.addView(detail);
        head.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        live = Ui.bold(activity, "CANLI", 13); live.setBackground(Ui.round(Color.WHITE, dp(6))); live.setTextColor(Ui.DARK); live.setPadding(dp(10), dp(3), dp(10), dp(3));
        head.addView(live);
        info.addView(head);
        progressRow = new LinearLayout(activity); progressRow.setGravity(Gravity.CENTER_VERTICAL); progressRow.setPadding(0, dp(12), 0, 0);
        elapsed = Ui.text(activity, "", 14, Color.WHITE); total = Ui.text(activity, "", 14, Ui.DIM);
        progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        progress.setSecondaryProgressTintList(android.content.res.ColorStateList.valueOf(0x99FFFFFF));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x66FFFFFF));
        progressRow.addView(elapsed);
        LinearLayout.LayoutParams bar = new LinearLayout.LayoutParams(0, dp(10), 1); bar.setMargins(dp(14), 0, dp(14), 0);
        progressRow.addView(progress, bar);
        progressRow.addView(total);
        info.addView(progressRow);
        // Solda kanal listesi, ortada oynatma, sağda favori ve seçenekler.
        FrameLayout controls = new FrameLayout(activity);
        leftGroup = new LinearLayout(activity); centerGroup = new LinearLayout(activity); rightGroup = new LinearLayout(activity);
        centerGroup.setGravity(Gravity.CENTER);
        addControl(leftGroup, R.drawable.pl_channels, "Kanallar", 50, this::showChannels);
        backButton = addControl(centerGroup, R.drawable.pl_rew, "10 sn geri", 52, () -> seek(-10000));
        playButton = addControl(centerGroup, R.drawable.pl_pause, "Duraklat", 66, this::togglePlay);
        forwardButton = addControl(centerGroup, R.drawable.pl_fwd, "10 sn ileri", 52, () -> seek(10000));
        favoriteButton = addControl(rightGroup, R.drawable.pl_star, "Favori", 50, this::toggleFavorite);
        addControl(rightGroup, R.drawable.pl_options, "Seçenekler", 50, this::showOptions);
        // Büyüyen seçili düğme satır sınırında kesilmesin.
        for (ViewGroup g : new ViewGroup[]{info, controls, leftGroup, centerGroup, rightGroup}) g.setClipChildren(false);
        controls.addView(leftGroup, new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT));
        controls.addView(centerGroup, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL));
        controls.addView(rightGroup, new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT));
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(-1, -2); below.topMargin = dp(8);
        info.addView(controls, below);
        root.addView(info, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        panel = column(); panel.setBackgroundColor(0xF214161A); panel.setPadding(dp(12), dp(18), dp(12), dp(12)); panel.setClickable(true);
        panelTitle = Ui.bold(activity, "", 21); panelTitle.setPadding(dp(10), 0, 0, dp(10));
        panel.addView(panelTitle);
        panelList = Ui.list(activity);
        panel.addView(panelList, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(panel, new FrameLayout.LayoutParams(dp(370), -1));

        problem = column(); problem.setGravity(Gravity.CENTER); problem.setBackgroundColor(0xE6000000);
        problemText = Ui.text(activity, "", 18, Color.WHITE); problemText.setGravity(Gravity.CENTER); problemText.setPadding(dp(80), 0, dp(80), dp(18));
        problem.addView(problemText);
        retryButton = Ui.button(activity, "Tekrar dene", () -> { retries = 0; start(false); });
        problem.addView(retryButton, new LinearLayout.LayoutParams(-2, -2));
        TextView other = Ui.button(activity, "Kanallar", this::showChannels);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.topMargin = dp(10);
        problem.addView(other, p);
        root.addView(problem, new FrameLayout.LayoutParams(-1, -1));

        digitsView = Ui.bold(activity, "", 40); digitsView.setPadding(dp(22), dp(8), dp(22), dp(8));
        digitsView.setBackground(Ui.round(0xCC000000, dp(14)));
        FrameLayout.LayoutParams d = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT); d.setMargins(dp(30), dp(24), 0, 0);
        root.addView(digitsView, d);
        info.setVisibility(View.GONE); panel.setVisibility(View.GONE); problem.setVisibility(View.GONE); digitsView.setVisibility(View.GONE);
    }

    private void tapped() { if (panelKind != null) closePanel(); else showInfo(info.getVisibility() != View.VISIBLE); }
    private int dp(float v) { return Ui.dp(activity, v); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(activity); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private Ui.Control addControl(LinearLayout group, int res, String name, int diameter, Runnable click) {
        Ui.Control c = new Ui.Control(activity, res, name, diameter, () -> { click.run(); keep(); });
        c.view.setId(View.generateViewId());
        group.addView(c.view, new LinearLayout.LayoutParams(dp(88), -2));
        return c;
    }
    private View catcher() { return root.getChildAt(1); }
    private void digitsViewVisible(boolean on) { digitsView.setVisibility(on ? View.VISIBLE : View.GONE); }

    Library.Item current() { return queue.isEmpty() ? null : queue.get(index); }

    // ---------- Oynatma ----------
    void play(List<Library.Item> channels, int at) {
        queue = new ArrayList<>(channels);
        wantsPlay = true;
        open(at);
    }
    private void open(int at) {
        remember();
        index = (at % queue.size() + queue.size()) % queue.size();
        retries = 0; forcedHls = false; resumeAt = 0; wantsPlay = true;
        library.watched(current());
        activity.playing(current().name);
        library.setText("last", current().url);
        closePanel();
        long saved = library.resumePosition(current().url);
        resumeAt = saved; wantsPlay = saved == 0;
        start(true);
        if (saved > 0) askResume(saved); else showInfo(true);
    }
    /** Seçim yapılmazsa bir süre sonra kaldığı yerden sürer. */
    private void askResume(long saved) {
        Ui.Rows rows = new Ui.Rows(activity, 17);
        rows.add("Devam et", clock(saved));
        rows.add("Baştan başlat", "");
        openPanel("resume", "Kaldığın yer", rows, 0, true, (a, v, i, id) -> {
            if (i == 1) {
                library.forgetPosition(current().url);
                resumeAt = 0;
                if (player != null) player.seekTo(0);
            }
            closePanel();
            showInfo(true);
        });
        handler.postDelayed(continueResume, 15000);
    }
    private void remember() {
        if (loadedUrl != null && seekable()) library.rememberPosition(loadedUrl, player.getCurrentPosition(), player.getDuration());
    }
    private void start(boolean fresh) {
        handler.removeCallbacks(retry);
        Library.Item item = current();
        if (item == null) return;
        if (player == null) create();
        problem.setVisibility(View.GONE);
        OkHttpDataSource.Factory http = new OkHttpDataSource.Factory(Library.HTTP);
        Map<String, String> headers = new HashMap<>();
        if (valid(item.referer)) headers.put("Referer", item.referer);
        if (valid(item.agent)) headers.put("User-Agent", item.agent);
        http.setDefaultRequestProperties(headers);
        MediaItem.Builder media = new MediaItem.Builder().setUri(item.url);
        if (forcedHls || item.hls || item.url.toLowerCase(Locale.ROOT).contains(".m3u8")) media.setMimeType(MimeTypes.APPLICATION_M3U8);
        if (fresh) player.setTrackSelectionParameters(preferred());
        loadedUrl = item.url;
        player.setMediaSource(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(activity, http)).createMediaSource(media.build()));
        if (resumeAt > 0) player.seekTo(resumeAt);
        player.prepare();
        player.setPlayWhenReady(wantsPlay);
        describe();
    }
    /** OkHttp'nin kabul etmeyeceği başlık değerleri gönderilmez. */
    private static boolean valid(String value) {
        if (value == null || value.isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) if (value.charAt(i) < 32 || value.charAt(i) > 126) return false;
        return true;
    }
    private TrackSelectionParameters preferred() {
        TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon()
            .clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE);
        int quality = library.number("quality");
        if (quality > 0) b.setMaxVideoSize(Integer.MAX_VALUE, quality);
        String language = library.text("language", "");
        b.setPreferredAudioLanguage(language.isEmpty() ? null : language);
        return b.build();
    }
    private void create() {
        player = new ExoPlayer.Builder(activity).build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) retries = 0;
                if (state == Player.STATE_ENDED) remember();
                describe();
            }
            @Override public void onPlayWhenReadyChanged(boolean play, int reason) { if (!play) remember(); describe(); }
            @Override public void onPlayerError(PlaybackException e) { failed(e); }
        });
        applyLevel();
        view.setPlayer(player);
        view.setResizeMode(RESIZE_MODES[Math.min(library.number("resize"), 2)]);
    }
    /** Hatanın sebebini ayırt etmeye yarayan ek bilgi: sunucu kodu veya bağlantı hatası türü. Adres ve başlık içermez. */
    private static String detail(PlaybackException e) {
        for (Throwable c = e; c != null; c = c.getCause()) {
            if (c instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
                return "\nSunucu yanıtı: " + ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) c).responseCode;
            if (c instanceof javax.net.ssl.SSLException) return "\nGüvenli bağlantı kurulamadı (TV'nin sertifika/saat ayarı?)";
            if (c instanceof java.net.UnknownHostException) return "\nSunucu adı çözülemedi (DNS/ağ)";
            if (c instanceof java.net.SocketTimeoutException) return "\nSunucu zaman aşımına uğradı";
        }
        return "";
    }
    private void failed(PlaybackException e) {
        spinner.setVisibility(View.GONE);
        // Yeniden deneme filmi başa sarmasın.
        if (!live() && player.getCurrentPosition() > 0) resumeAt = player.getCurrentPosition();
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player.seekToDefaultPosition(); player.prepare(); return; }
        // Uzantısız HLS adresleri ilk denemede tanınmayabilir.
        if (!forcedHls && (e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)) {
            forcedHls = true; start(false); return;
        }
        if (retries++ < 2 && e.errorCode >= 2000 && e.errorCode < 3000) { handler.postDelayed(retry, 2500); return; }
        closePanel();
        showInfo(false);
        problemText.setText("Bu yayın açılamadı.\n" + current().name + "\n(" + e.getErrorCodeName() + ")" + detail(e)
            + "\n▲▼ ile başka kanala geçebilirsin.");
        problem.setVisibility(View.VISIBLE);
        retryButton.requestFocus();
    }
    private boolean live() { return player != null && player.isCurrentMediaItemLive(); }
    private boolean seekable() { return player != null && !live() && player.isCurrentMediaItemSeekable() && player.getDuration() > 0; }
    private static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
    private void describe() {
        Library.Item item = current();
        if (item == null || player == null) return;
        number.setText(String.valueOf(index + 1));
        title.setText(item.name);
        StringBuilder s = new StringBuilder(item.group);
        Format video = player.getVideoFormat();
        if (video != null && video.height > 0) s.append(" • ").append(video.height).append('p');
        if (sleep > 0) s.append(" • Uyku: ").append(sleep).append(" dk");
        detail.setText(s);
        live.setVisibility(live() ? View.VISIBLE : View.GONE);
        boolean movable = seekable();
        progressRow.setVisibility(movable ? View.VISIBLE : View.GONE);
        if (movable) {
            long length = player.getDuration();
            elapsed.setText(clock(player.getCurrentPosition()));
            total.setText(clock(length));
            progress.setProgress((int) (player.getCurrentPosition() * 1000 / length));
            progress.setSecondaryProgress((int) (player.getBufferedPosition() * 1000 / length));
        }
        backButton.view.setVisibility(movable ? View.VISIBLE : View.GONE);
        forwardButton.view.setVisibility(movable ? View.VISIBLE : View.GONE);
        boolean playing = player.getPlayWhenReady();
        playButton.set(playing ? R.drawable.pl_pause : R.drawable.pl_play, playing ? "Duraklat" : "Oynat");
        boolean liked = library.favorite(item);
        favoriteButton.set(liked ? R.drawable.pl_star_full : R.drawable.pl_star, liked ? "Favoride" : "Favori");
    }
    private void togglePlay() {
        if (player == null) return;
        if (player.getPlaybackState() == Player.STATE_ENDED) { player.seekTo(0); player.play(); }
        else player.setPlayWhenReady(!player.getPlayWhenReady());
        wantsPlay = player.getPlayWhenReady();
    }
    private void seek(long by) {
        if (seekable()) player.seekTo(Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + by)));
        describe();
    }
    // ---------- Telefon kumandası ----------
    /** Sarılabiliyorsa toplam süre, değilse 0. */
    long duration() { return seekable() ? player.getDuration() : 0; }
    long position() { return seekable() ? Math.max(0, player.getCurrentPosition()) : 0; }
    boolean isLive() { return live(); }
    void seekTo(long ms) {
        if (!seekable()) return;
        leaveResume();
        player.seekTo(Math.max(0, Math.min(player.getDuration(), ms)));
        showInfo(true);
        describe();
    }
    /** Sistem sesi değiştirilemeyen cihazlarda yalnızca oynatıcının sesi ayarlanır. */
    int level() { return level; }
    boolean silenced() { return silenced; }
    void changeLevel(int step) { level = Math.max(0, Math.min(100, level + step)); silenced = false; applyLevel(); }
    void toggleSilence() { silenced = !silenced; applyLevel(); }
    private void applyLevel() { if (player != null) player.setVolume(silenced ? 0 : level / 100f); }

    private void toggleFavorite() {
        if (current() == null) return;
        activity.toast(library.toggleFavorite(current()) ? "Favorilere eklendi" : "Favorilerden çıkarıldı");
        describe();
    }

    // ---------- Görünürlük ----------
    private void showInfo(boolean show) {
        handler.removeCallbacks(hide);
        boolean was = info.getVisibility() == View.VISIBLE;
        if (show && (panelKind != null || problem.getVisibility() == View.VISIBLE)) return;
        info.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            describe();
            if (!was) playButton.view.requestFocus();
            keep();
        } else if (panelKind == null) catcher().requestFocus();
    }
    private void keep() {
        handler.removeCallbacks(hide);
        if (info.getVisibility() == View.VISIBLE && wantsPlay) handler.postDelayed(hide, HIDE_AFTER);
    }
    private void openPanel(String kind, String name, Ui.Rows rows, int selected, boolean right, AdapterView.OnItemClickListener click) {
        handler.removeCallbacks(hide);
        panelKind = kind;
        info.setVisibility(View.GONE);
        problem.setVisibility(View.GONE);
        panelTitle.setText(name);
        panelList.setAdapter(rows);
        panelList.setOnItemClickListener(click);
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) panel.getLayoutParams();
        p.gravity = right ? Gravity.RIGHT : Gravity.LEFT;
        panel.setLayoutParams(p);
        panel.setVisibility(View.VISIBLE);
        panelList.requestFocus();
        panelList.setSelection(Math.max(0, selected));
    }
    /** "Kaldığın yer" sorusu hangi yoldan kapanırsa kapansın oynatma sürer. */
    private void closePanel() {
        if (panelKind == null) return;
        boolean asking = panelKind.equals("resume");
        panelKind = null;
        panel.setVisibility(View.GONE);
        catcher().requestFocus();
        if (asking) {
            handler.removeCallbacks(continueResume);
            wantsPlay = true;
            if (player != null) player.play();
        }
    }
    private void leaveResume() { if ("resume".equals(panelKind)) closePanel(); }
    private void showChannels() {
        Ui.Rows rows = new Ui.Rows(activity, 17);
        for (int i = 0; i < queue.size(); i++) rows.add((i + 1) + "  " + queue.get(i).name, i == index ? "▶" : "");
        openPanel("channels", "Kanallar", rows, index, false, (a, v, i, id) -> open(i));
    }
    private String sleepName() { return sleep == 0 ? "Kapalı" : sleep + " dk"; }
    private void showOptions() { showOptions(0); }
    private void showOptions(int selected) {
        Ui.Rows rows = new Ui.Rows(activity, 17);
        rows.add("Kalite", "›"); rows.add("Ses dili", "›"); rows.add("Altyazı", "›");
        rows.add("Görüntü", RESIZE[Math.min(library.number("resize"), 2)]);
        rows.add("Uyku zamanlayıcı", sleepName());
        rows.add("Kanal listesi", "›"); rows.add("Ana ekran", "");
        openPanel("options", "Seçenekler", rows, selected, true, (a, v, i, id) -> {
            if (i == 0) showTracks(C.TRACK_TYPE_VIDEO, "Kalite");
            else if (i == 1) showTracks(C.TRACK_TYPE_AUDIO, "Ses dili");
            else if (i == 2) showTracks(C.TRACK_TYPE_TEXT, "Altyazı");
            else if (i == 3) {
                int next = (library.number("resize") + 1) % 3;
                library.setNumber("resize", next);
                view.setResizeMode(RESIZE_MODES[next]);
                showOptions(3);
            } else if (i == 4) {
                int at = 0;
                for (int k = 0; k < SLEEP.length; k++) if (SLEEP[k] == sleep) at = k;
                sleep = SLEEP[(at + 1) % SLEEP.length];
                handler.removeCallbacks(sleepNow);
                if (sleep > 0) handler.postDelayed(sleepNow, sleep * 60000L);
                showOptions(4);
            } else if (i == 5) showChannels();
            else activity.showHome();
        });
    }
    private void showTracks(int type, String name) {
        if (player == null) return;
        Ui.Rows rows = new Ui.Rows(activity, 17);
        List<Runnable> actions = new ArrayList<>();
        rows.add(type == C.TRACK_TYPE_TEXT ? "Kapalı" : "Otomatik", "");
        actions.add(() -> {
            TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type);
            if (type == C.TRACK_TYPE_TEXT) b.setTrackTypeDisabled(type, true);
            if (type == C.TRACK_TYPE_VIDEO) b.setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE);
            player.setTrackSelectionParameters(b.build());
        });
        Set<String> seen = new HashSet<>();
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                Format f = group.getTrackFormat(i);
                String label = type == C.TRACK_TYPE_VIDEO ? (f.height > 0 ? f.height + "p" : "Video " + rows.getCount())
                    : f.label != null ? f.label : f.language != null ? new Locale(f.language).getDisplayLanguage(new Locale("tr"))
                    : (type == C.TRACK_TYPE_AUDIO ? "Ses " : "Altyazı ") + rows.getCount();
                if (type == C.TRACK_TYPE_VIDEO && !seen.add(label)) continue;
                int track = i;
                rows.add(label, group.isTrackSelected(i) && type != C.TRACK_TYPE_VIDEO ? "✓" : "");
                actions.add(() -> player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(type, false).setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), track)).build()));
            }
        }
        openPanel("tracks", name, rows, 0, true, (a, v, i, id) -> {
            actions.get(i).run();
            closePanel();
            showInfo(true);
        });
    }

    // ---------- Kumanda ----------
    /** true dönerse tuş burada işlendi. */
    boolean key(int code) {
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            if (digits.length() >= 5) digits = "";
            digits += code - KeyEvent.KEYCODE_0;
            digitsView.setText(digits); digitsViewVisible(true);
            handler.removeCallbacks(jumpToDigits); handler.postDelayed(jumpToDigits, 1500);
            return true;
        }
        if ("resume".equals(panelKind)) {
            // Oynatma tuşları soruyu "devam et" sayar.
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY) { closePanel(); showInfo(true); return true; }
            if (code == KeyEvent.KEYCODE_MEDIA_PAUSE || code == KeyEvent.KEYCODE_MEDIA_STOP
                    || code == KeyEvent.KEYCODE_MEDIA_REWIND || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) closePanel();
        }
        switch (code) {
            case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_MEDIA_NEXT: open(index + 1); return true;
            case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: open(index - 1); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: togglePlay(); showInfo(true); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY: wantsPlay = true; if (player != null) player.play(); showInfo(true); return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: case KeyEvent.KEYCODE_MEDIA_STOP: wantsPlay = false; if (player != null) player.pause(); showInfo(true); return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND: seek(-10000); showInfo(true); return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: seek(10000); showInfo(true); return true;
            case KeyEvent.KEYCODE_BOOKMARK: toggleFavorite(); return true;
        }
        boolean broken = problem.getVisibility() == View.VISIBLE;
        if (broken && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)
                && (code == KeyEvent.KEYCODE_DPAD_UP ? retryButton.isFocused() : !retryButton.isFocused())) {
            open(index + (code == KeyEvent.KEYCODE_DPAD_UP ? 1 : -1)); return true;
        }
        if (panelKind != null) {
            if (code == KeyEvent.KEYCODE_MENU) { closePanel(); return true; }
            // Panel açıkken odak listeden çıkmaz.
            return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT;
        }
        if (code == KeyEvent.KEYCODE_MENU) { showOptions(); return true; }
        if (broken) return false;
        if (info.getVisibility() != View.VISIBLE) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_UP: open(index + 1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: open(index - 1); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: showChannels(); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: showOptions(); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: showInfo(true); return true;
                default: return false;
            }
        }
        keep();
        return code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
    }
    /** true dönerse oynatıcı içinde bir adım geri gidildi. */
    boolean back() {
        if ("tracks".equals(panelKind)) { showOptions(); return true; }
        if (panelKind != null) {
            closePanel();
            if (player != null && player.getPlayerError() != null) { problem.setVisibility(View.VISIBLE); retryButton.requestFocus(); }
            else showInfo(true);
            return true;
        }
        if (info.getVisibility() == View.VISIBLE) { showInfo(false); return true; }
        return false;
    }

    // ---------- Yaşam döngüsü ----------
    void resume() {
        handler.removeCallbacks(tick); handler.post(tick);
        if (player == null && current() != null) { start(true); showInfo(true); }
        if ("resume".equals(panelKind)) { handler.removeCallbacks(continueResume); handler.postDelayed(continueResume, 15000); }
    }
    /** Ekrandan ayrılınca oynatıcı ve bağlantı bırakılır. */
    void release() {
        handler.removeCallbacks(continueResume);
        handler.removeCallbacks(tick); handler.removeCallbacks(retry); handler.removeCallbacks(hide); handler.removeCallbacks(jumpToDigits);
        digits = ""; digitsViewVisible(false);
        if (player == null) return;
        remember();
        // Henüz hazır olmadan çıkılırsa gidilecek konum korunur.
        if (seekable()) resumeAt = player.getCurrentPosition(); else if (live()) resumeAt = 0;
        loadedUrl = null;
        view.setPlayer(null);
        player.release();
        player = null;
    }
    void close() {
        release();
        handler.removeCallbacks(sleepNow); sleep = 0;
        closePanel();
        info.setVisibility(View.GONE); problem.setVisibility(View.GONE);
        queue = new ArrayList<>(); index = 0;
    }
}
