package com.darkness.sparkytv;

import android.graphics.drawable.GradientDrawable;
import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.graphics.Color;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends Activity implements Server.App {
    private enum Screen { PAIR, HOME, MENU, PLAYER }
    private static final String RECENT = "Son izlenenler", FAVORITES = "Favoriler", ALL = "Tüm kanallar";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private final Ui.Logos logos = new Ui.Logos();
    private final Set<Integer> consumed = new HashSet<>();
    private Library library;
    private Server server;
    private NsdManager nsd;
    private NsdManager.RegistrationListener registration;
    private int port;

    private FrameLayout root;
    private TextView toastView, codeView, addressView, heading, status, emptyView;
    private Screen screen;
    private View home, pair, menu;
    private PlayerScreen player;
    private ListView categoryList, menuList;
    private FrameLayout hero;
    private ImageView heroImage;
    private TextView heroTitle, heroMeta, heroText;
    private Library.Item heroItem;
    private boolean posterMode;
    private GridView grid;
    private Ui.Rows categoryRows;
    private final List<String> categories = new ArrayList<>();
    private String category = RECENT;
    /** Kullanıcı bir bölüm seçene kadar açılış bölümü liste yüklendikçe belirlenir. */
    private boolean picked;
    private final List<Library.Item> shown = new ArrayList<>();
    private Set<String> favorites = new HashSet<>();
    private BaseAdapter gridAdapter;
    private Runnable menuBack;
    private boolean loaded, started;

    private final Runnable hideToast = () -> toastView.setVisibility(View.GONE);
    private final Runnable watchCode = new Runnable() {
        @Override public void run() {
            if (screen != Screen.PAIR) return;
            showCode();
            main.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        library = new Library(getApplicationContext());
        server = new Server(this);
        nsd = (NsdManager) getSystemService(Context.NSD_SERVICE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this); root.setBackgroundColor(Ui.BG);
        home = buildHome();
        player = new PlayerScreen(this, library);
        root.addView(home); root.addView(player.root);
        pair = new FrameLayout(this); menu = new FrameLayout(this);
        root.addView(pair); root.addView(menu);
        toastView = Ui.bold(this, "", 17);
        toastView.setTextColor(Ui.DARK); toastView.setBackground(Ui.round(Color.WHITE, dp(14))); toastView.setPadding(dp(20), dp(13), dp(20), dp(13));
        FrameLayout.LayoutParams t = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT); t.setMargins(dp(24), dp(20), dp(24), 0);
        root.addView(toastView, t);
        toastView.setVisibility(View.GONE);
        setContentView(root);
        fullscreen();
        if (library.tokens().isEmpty()) showPair(); else showHome();
        background.execute(() -> {
            library.load();
            main.post(() -> {
                if (isDestroyed()) return;
                loaded = true;
                reload();
                if (screen == Screen.HOME && library.number("resumeLast") == 1) openLast();
            });
        });
    }
    private void openLast() {
        String last = library.text("last", "");
        List<Library.Item> all = library.items();
        for (int i = 0; i < all.size(); i++) if (all.get(i).url.equals(last)) { open(all, i); return; }
    }
    private void fullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) fullscreen(); }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        try { port = server.start(); announce(); }
        catch (IOException e) { port = 0; toast("Telefon bağlantısı açılamadı"); }
        if (screen == Screen.PAIR) showPair();
        if (screen == Screen.PLAYER) player.resume();
    }
    @Override protected void onStop() {
        started = false;
        player.release();
        server.closePairing();
        server.stop();
        if (registration != null) {
            try { nsd.unregisterService(registration); } catch (IllegalArgumentException ignored) {}
            registration = null;
        }
        super.onStop();
    }
    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        background.shutdown();
        super.onDestroy();
    }
    /** Telefonun TV'yi kendiliğinden bulabilmesi için ağda duyurulur. */
    private void announce() {
        if (registration != null || nsd == null) return;
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceName(name()); info.setServiceType("_sparkytv._tcp"); info.setPort(port);
        registration = new NsdManager.RegistrationListener() {
            @Override public void onRegistrationFailed(NsdServiceInfo s, int error) {}
            @Override public void onUnregistrationFailed(NsdServiceInfo s, int error) {}
            @Override public void onServiceRegistered(NsdServiceInfo s) {}
            @Override public void onServiceUnregistered(NsdServiceInfo s) {}
        };
        try { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration); }
        catch (RuntimeException e) { registration = null; }
    }
    private static String address() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || !n.getName().matches("(wlan|eth|ap|swlan).*")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
            }
        } catch (SocketException ignored) {}
        return null;
    }

    // ---------- Server.App (arka plan iş parçacığından çağrılır) ----------
    @Override public String name() {
        String n = Settings.Global.getString(getContentResolver(), "device_name");
        if (n == null || n.trim().isEmpty()) n = Build.MODEL;
        n = n.replaceAll("[\"\\\\\\p{Cntrl}]", "").trim();
        return n.length() > 40 ? n.substring(0, 40) : n;
    }
    @Override public Set<String> tokens() { return library.tokens(); }
    @Override public void addToken(String token) { library.addToken(token); }
    @Override public void paired() {
        main.post(() -> { toast("Telefon eşleşti"); if (screen == Screen.PAIR) showHome(); });
    }
    @Override public String handle(String path, String body) throws Exception {
        if (path.equals("/add")) {
            JSONArray in = new JSONObject(body).getJSONArray("sources"), results = new JSONArray();
            int channels = 0, failed = 0;
            for (int i = 0; i < Math.min(in.length(), 100); i++) {
                JSONObject r = library.add(in.getJSONObject(i));
                if (r.optBoolean("ok")) channels += r.optInt("channels"); else failed++;
                results.put(r);
            }
            library.load();
            String message = (channels > 0 ? "Telefondan " + channels + " kanal geldi" : "Kanal eklenemedi") + (failed > 0 ? " (" + failed + " hata)" : "");
            main.post(() -> { toast(message); reload(); });
            return new JSONObject().put("results", results).toString();
        }
        if (path.equals("/key")) {
            main.post(() -> remote(body.trim()));
            return "{}";
        }
        if (path.equals("/status")) {
            // Oynatıcı yalnızca ana iş parçacığından okunabilir.
            FutureTask<String> task = new FutureTask<>(this::statusJson);
            main.post(task);
            return task.get(2, TimeUnit.SECONDS);
        }
        throw new JSONException("bilinmeyen istek");
    }
    private volatile String playingName = "";

    private String statusJson() throws JSONException {
        boolean watching = started && screen == Screen.PLAYER;
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        boolean fixed = audio.isVolumeFixed();
        int max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        return new JSONObject().put("playing", playingName)
            .put("position", watching ? player.position() : 0).put("duration", watching ? player.duration() : 0)
            .put("live", watching && player.isLive()).put("watching", watching)
            .put("volume", fixed ? player.level() : Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max))
            .put("muted", fixed ? player.silenced() : audio.isStreamMute(AudioManager.STREAM_MUSIC))
            .put("appVolume", fixed).toString();
    }
    /** direction: AudioManager.ADJUST_RAISE, ADJUST_LOWER veya ADJUST_TOGGLE_MUTE. */
    private void changeVolume(int direction) {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (!audio.isVolumeFixed()) {
            try { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI); }
            catch (SecurityException e) { toast("Bu TV'de ses buradan değiştirilemiyor"); }
            return;
        }
        if (direction == AudioManager.ADJUST_TOGGLE_MUTE) player.toggleSilence();
        else player.changeLevel(direction == AudioManager.ADJUST_RAISE ? 10 : -10);
        toast(player.silenced() ? "Uygulama sesi kapalı" : "Uygulama sesi %" + player.level());
    }

    private void remote(String k) {
        if (!started) return;
        long target = Commands.seekTarget(k);
        if (target >= 0) { if (screen == Screen.PLAYER) player.seekTo(target); return; }
        if (k.equals("volup")) { changeVolume(AudioManager.ADJUST_RAISE); return; }
        if (k.equals("voldown")) { changeVolume(AudioManager.ADJUST_LOWER); return; }
        if (k.equals("mute")) { changeVolume(AudioManager.ADJUST_TOGGLE_MUTE); return; }
        int code;
        switch (k) {
            case "up": code = KeyEvent.KEYCODE_DPAD_UP; break;
            case "down": code = KeyEvent.KEYCODE_DPAD_DOWN; break;
            case "left": code = KeyEvent.KEYCODE_DPAD_LEFT; break;
            case "right": code = KeyEvent.KEYCODE_DPAD_RIGHT; break;
            case "ok": code = KeyEvent.KEYCODE_DPAD_CENTER; break;
            // Telefondaki Geri tuşu uygulamayı kapatmaz; kapanırsa telefon TV'ye ulaşamaz.
            case "back": if (screen != Screen.HOME || !categoryList.isFocused()) back(); return;
            case "menu": code = KeyEvent.KEYCODE_MENU; break;
            case "fav": code = KeyEvent.KEYCODE_BOOKMARK; break;
            case "chup": code = KeyEvent.KEYCODE_CHANNEL_UP; break;
            case "chdown": code = KeyEvent.KEYCODE_CHANNEL_DOWN; break;
            case "play": code = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; break;
            case "rew": code = KeyEvent.KEYCODE_MEDIA_REWIND; break;
            case "ffw": code = KeyEvent.KEYCODE_MEDIA_FAST_FORWARD; break;
            default: return;
        }
        if (getCurrentFocus() == null) focusDefault();
        long now = SystemClock.uptimeMillis();
        boolean handled = dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
        // Gerçek kumandada odak taşımayı sistem yapar; telefondan gelen tuşta burada yapılır.
        View focus = getCurrentFocus();
        if (!handled && focus != null) {
            int direction = code == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : code == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                : code == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : code == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
            if (direction != 0) {
                View next = focus.focusSearch(direction);
                if (next != null) next.requestFocus(direction);
            }
        }
        dispatchKeyEvent(new KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0));
    }

    // ---------- Tuşlar ----------
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_UP && consumed.remove(code)) return true;
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) { consumed.add(code); back(); }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            boolean used = false;
            if (screen == Screen.PLAYER) used = player.key(code);
            else if (screen == Screen.HOME && code == KeyEvent.KEYCODE_MENU) { showSettings(0); used = true; }
            else if (screen == Screen.HOME && code == KeyEvent.KEYCODE_BOOKMARK) {
                int at = grid.getSelectedItemPosition();
                if (grid.isFocused() && at >= 0 && at < shown.size()) toggleFavorite(shown.get(at));
                used = true;
            }
            if (used) { consumed.add(code); return true; }
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed() { back(); }
    private void back() {
        if (screen == Screen.PLAYER) { if (!player.back()) showHome(); }
        else if (screen == Screen.MENU) menuBack.run();
        else if (screen == Screen.PAIR) showHome();
        else if (categoryList.isFocused()) finish();
        else categoryList.requestFocus();
    }
    private void focusDefault() {
        if (screen == Screen.HOME) categoryList.requestFocus();
        else if (screen == Screen.MENU) menuList.requestFocus();
        else if (screen == Screen.PLAYER) player.root.getChildAt(1).requestFocus();
        else pair.requestFocus();
    }

    private void switchTo(Screen next) {
        if (screen == Screen.PAIR && next != Screen.PAIR) server.closePairing();
        if (screen == Screen.PLAYER && next != Screen.PLAYER) { player.close(); playingName = ""; }
        screen = next;
        home.setVisibility(next == Screen.HOME ? View.VISIBLE : View.GONE);
        pair.setVisibility(next == Screen.PAIR ? View.VISIBLE : View.GONE);
        menu.setVisibility(next == Screen.MENU ? View.VISIBLE : View.GONE);
        player.root.setVisibility(next == Screen.PLAYER ? View.VISIBLE : View.GONE);
    }
    private int dp(float v) { return Ui.dp(this, v); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout logo(int size) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL);
        ImageView i = new ImageView(this); i.setImageResource(R.drawable.ic_mark);
        l.addView(i, new LinearLayout.LayoutParams(dp(size + 10), dp(size + 10)));
        TextView t = Ui.bold(this, "Sparky TV", size); t.setPadding(dp(10), 0, 0, 0); l.addView(t);
        return l;
    }
    void toast(String message) {
        main.removeCallbacks(hideToast);
        toastView.setText(message); toastView.setVisibility(View.VISIBLE); toastView.bringToFront();
        main.postDelayed(hideToast, 3500);
    }

    // ---------- Eşleştirme ----------
    private void showPair() {
        switchTo(Screen.PAIR);
        server.openPairing();
        FrameLayout holder = (FrameLayout) pair;
        holder.removeAllViews();
        holder.setBackgroundColor(Ui.BG);
        LinearLayout l = column(); l.setGravity(Gravity.CENTER_HORIZONTAL); l.setPadding(dp(40), 0, dp(40), 0);
        l.addView(logo(26), new LinearLayout.LayoutParams(-2, -2));
        TextView what = Ui.text(this, "Telefonda Sparky Link uygulamasını aç, \"" + name() + "\" adlı TV'yi seç ve bu kodu yaz", 17, Ui.DIM);
        what.setGravity(Gravity.CENTER); what.setPadding(0, dp(22), 0, dp(6));
        l.addView(what);
        codeView = Ui.bold(this, "", 62); codeView.setLetterSpacing(0.12f); l.addView(codeView, new LinearLayout.LayoutParams(-2, -2));
        addressView = Ui.text(this, "", 16, Ui.DIM); addressView.setGravity(Gravity.CENTER); addressView.setPadding(0, dp(8), 0, dp(20));
        l.addView(addressView);
        TextView skip = Ui.button(this, "Şimdilik geç", this::showHome);
        l.addView(skip, new LinearLayout.LayoutParams(-2, -2));
        holder.addView(l, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        showCode();
        main.removeCallbacks(watchCode); main.postDelayed(watchCode, 1000);
        skip.requestFocus();
    }
    private void showCode() {
        String c = server.code();
        if (c != null) codeView.setText(c.substring(0, 3) + " " + c.substring(3));
        String a = address();
        addressView.setText("Telefon ve TV aynı Wi‑Fi'de olmalı\n" + (a == null || port == 0 ? "Ağ bağlantısı bulunamadı"
            : "Elle bağlanma adresi: " + a + (port == Server.FIRST_PORT ? "" : ":" + port)));
    }

    // ---------- Ana ekran ----------
    private View buildHome() {
        LinearLayout l = new LinearLayout(this);
        LinearLayout rail = column(); rail.setBackgroundColor(Ui.PANEL); rail.setPadding(dp(12), dp(18), dp(12), dp(8));
        LinearLayout brand = new LinearLayout(this); brand.setGravity(Gravity.CENTER_VERTICAL); brand.setPadding(dp(8), 0, dp(6), dp(12));
        brand.addView(logo(19), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView gear = Ui.iconButton(this, R.drawable.pl_gear, "Ayarlar", () -> showSettings(0));
        gear.setId(View.generateViewId());
        brand.addView(gear, new LinearLayout.LayoutParams(dp(40), dp(40)));
        rail.addView(brand);
        categoryList = Ui.list(this); categoryList.setId(View.generateViewId());
        categoryRows = new Ui.Rows(this, 17);
        categoryList.setAdapter(categoryRows);
        rail.addView(categoryList, new LinearLayout.LayoutParams(-1, 0, 1));
        l.addView(rail, new LinearLayout.LayoutParams(dp(250), -1));
        LinearLayout content = column(); content.setPadding(dp(20), dp(18), dp(20), dp(6));
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(dp(4), 0, 0, dp(12));
        heading = Ui.line(Ui.bold(this, RECENT, 25)); head.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        status = Ui.text(this, "", 14, Ui.DIM); head.addView(status);
        buildHero();
        content.setClipToPadding(false);
        LinearLayout.LayoutParams top = new LinearLayout.LayoutParams(-1, dp(226)); top.setMargins(-dp(20), -dp(18), -dp(20), 0);
        content.addView(hero, top);
        content.addView(head);
        FrameLayout body = new FrameLayout(this);
        grid = new GridView(this); grid.setId(View.generateViewId());
        grid.setNumColumns(3); grid.setHorizontalSpacing(dp(12)); grid.setVerticalSpacing(dp(12));
        grid.setSelector(Ui.selector(this)); grid.setDrawSelectorOnTop(true); grid.setVerticalScrollBarEnabled(false);
        grid.setPadding(dp(4), dp(4), dp(4), dp(4)); grid.setClipToPadding(false);
        gridAdapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) { return card(shown.get(i), old); }
        };
        grid.setAdapter(gridAdapter);
        grid.setOnItemClickListener((a, v, i, id) -> open(shown, i));
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int i, long id) { if (posterMode && i < shown.size()) showHero(shown.get(i)); }
            @Override public void onNothingSelected(AdapterView<?> a) {}
        });
        grid.setOnItemLongClickListener((a, v, i, id) -> { toggleFavorite(shown.get(i)); return true; });
        body.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        emptyView = Ui.text(this, "", 17, Ui.DIM); emptyView.setGravity(Gravity.CENTER);
        body.addView(emptyView, new FrameLayout.LayoutParams(-1, -1));
        content.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        l.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
        categoryList.setNextFocusRightId(grid.getId());
        categoryList.setNextFocusUpId(gear.getId());
        gear.setNextFocusDownId(categoryList.getId());
        gear.setNextFocusRightId(grid.getId());
        grid.setNextFocusLeftId(categoryList.getId());
        categoryList.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int i, long id) {
                // "Tüm kanallar" açıkken listenin kendiliğinden yaptığı seçim sayılmaz.
                if (a.hasFocus() && i < categories.size() && !categories.get(i).equals(category)) { category = categories.get(i); picked = true; fillGrid(true); }
            }
            @Override public void onNothingSelected(AdapterView<?> a) {}
        });
        categoryList.setOnItemClickListener((a, v, i, id) -> {
            category = categories.get(i); picked = true; fillGrid(true);
            if (!shown.isEmpty()) grid.requestFocus();
        });
        return l;
    }
    // ---------- Afişli görünüm ----------
    private void buildHero() {
        hero = new FrameLayout(this);
        heroImage = new ImageView(this); heroImage.setScaleType(ImageView.ScaleType.CENTER_CROP); heroImage.setAlpha(0.6f);
        hero.addView(heroImage, new FrameLayout.LayoutParams(-1, -1));
        // Yazılar okunsun diye soldan ve alttan arka plana karışır.
        View side = new View(this);
        side.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.BG, 0xCC0C0D10, 0x220C0D10}));
        hero.addView(side, new FrameLayout.LayoutParams(-1, -1));
        View floor = new View(this);
        floor.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{Ui.BG, 0x000C0D10, 0x000C0D10}));
        hero.addView(floor, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout text = column(); text.setPadding(dp(24), dp(24), dp(24), 0);
        heroTitle = Ui.line(Ui.bold(this, "", 28));
        heroMeta = Ui.line(Ui.text(this, "", 15, 0xFFD4D4D8)); heroMeta.setPadding(0, dp(4), 0, 0);
        heroText = Ui.text(this, "", 14, 0xFFD4D4D8); heroText.setMaxLines(4); heroText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heroText.setPadding(0, dp(10), 0, 0);
        text.addView(heroTitle); text.addView(heroMeta); text.addView(heroText);
        hero.addView(text, new FrameLayout.LayoutParams(dp(520), -1));
        hero.setVisibility(View.GONE);
    }
    private void showHero(Library.Item item) {
        heroItem = item;
        heroTitle.setText(item.name);
        StringBuilder meta = new StringBuilder(item.score.isEmpty() ? "" : "★ " + item.score);
        for (String part : new String[]{item.year, item.kind.isEmpty() ? item.group : item.kind})
            if (!part.isEmpty()) meta.append(meta.length() > 0 ? "   •   " : "").append(part);
        heroMeta.setText(meta);
        heroText.setText(item.overview);
        logos.art(item.backdrop, heroImage, 800, () -> { if (heroItem == item) showHero(item); });
    }
    /** Gösterilenlerin en az yarısında afiş varsa afişli düzene geçilir; kanal listeleri eski düzende kalır. */
    private void arrange() {
        int with = 0;
        for (Library.Item i : shown) if (!i.poster.isEmpty()) with++;
        boolean posters = with > 0 && with * 2 >= shown.size();
        hero.setVisibility(posters ? View.VISIBLE : View.GONE);
        if (posters == posterMode) return;
        posterMode = posters;
        grid.setNumColumns(posters ? 5 : 3);
        // Eski türdeki kartlar yeniden kullanılmasın.
        grid.setAdapter(gridAdapter);
    }
    private View posterCard(Library.Item item, View old) {
        LinearLayout c = old != null && "poster".equals(old.getTag()) ? (LinearLayout) old : null;
        if (c == null) {
            c = column(); c.setTag("poster"); c.setPadding(dp(5), dp(5), dp(5), dp(5));
            FrameLayout art = new FrameLayout(this);
            art.setBackground(Ui.round(Ui.CARD, dp(10))); art.setClipToOutline(true);
            TextView initials = Ui.bold(this, "", 28); initials.setGravity(Gravity.CENTER);
            art.addView(initials, new FrameLayout.LayoutParams(-1, -1));
            ImageView image = new ImageView(this); image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.addView(image, new FrameLayout.LayoutParams(-1, -1));
            // Sütun genişliğinin 1,5 katı; alçak ekranlarda sığacak kadar.
            int screenWidth = getResources().getDisplayMetrics().widthPixels, screenHeight = getResources().getDisplayMetrics().heightPixels;
            int width = (screenWidth - dp(250 + 40 + 8) - 4 * dp(12)) / 5 - dp(10);
            int height = Math.max(dp(110), Math.min(width * 3 / 2, screenHeight - dp(226 + 62 + 40)));
            c.addView(art, new LinearLayout.LayoutParams(-1, height));
            TextView name = Ui.line(Ui.text(this, "", 13, Color.WHITE)); name.setPadding(0, dp(5), 0, 0); c.addView(name);
        }
        FrameLayout art = (FrameLayout) c.getChildAt(0);
        TextView initials = (TextView) art.getChildAt(0);
        String name = item.name.trim();
        initials.setText(name.substring(0, Math.min(2, name.length())).toUpperCase(new Locale("tr")));
        logos.art(item.poster, (ImageView) art.getChildAt(1), 520, () -> gridAdapter.notifyDataSetChanged());
        ((TextView) c.getChildAt(1)).setText((favorites.contains(item.url) ? "★ " : "") + item.name);
        return c;
    }
    private View card(Library.Item item, View old) {
        if (posterMode) return posterCard(item, old);
        LinearLayout c = old != null && old.getTag() == null ? (LinearLayout) old : null;
        if (c == null) {
            c = column(); c.setBackground(Ui.round(Ui.CARD, dp(12))); c.setPadding(dp(9), dp(9), dp(9), dp(8));
            FrameLayout art = new FrameLayout(this);
            ImageView image = new ImageView(this); image.setScaleType(ImageView.ScaleType.FIT_CENTER); image.setPadding(dp(8), dp(8), dp(8), dp(8));
            art.addView(image, new FrameLayout.LayoutParams(-1, -1));
            TextView initials = Ui.bold(this, "", 25); initials.setGravity(Gravity.CENTER);
            art.addView(initials, new FrameLayout.LayoutParams(-1, -1));
            c.addView(art, new LinearLayout.LayoutParams(-1, dp(76)));
            TextView name = Ui.line(Ui.bold(this, "", 15)); name.setPadding(0, dp(5), 0, 0); c.addView(name);
            c.addView(Ui.line(Ui.text(this, "", 12, Ui.DIM)));
        }
        FrameLayout art = (FrameLayout) c.getChildAt(0);
        logos.show(item, (ImageView) art.getChildAt(0), (TextView) art.getChildAt(1), () -> gridAdapter.notifyDataSetChanged());
        ((TextView) c.getChildAt(1)).setText((favorites.contains(item.url) ? "★ " : "") + item.name);
        ((TextView) c.getChildAt(2)).setText(item.group);
        return c;
    }
    private void toggleFavorite(Library.Item item) {
        toast(library.toggleFavorite(item) ? "Favorilere eklendi" : "Favorilerden çıkarıldı");
        favorites = library.favorites();
        if (category.equals(FAVORITES)) fillGrid(false); else gridAdapter.notifyDataSetChanged();
    }
    /** Kanal listesi veya favoriler değiştiğinde ana ekranı yeniler. */
    private void reload() {
        LinkedHashSet<String> groups = new LinkedHashSet<>();
        for (Library.Item i : library.items()) groups.add(i.group);
        categories.clear();
        categories.add(RECENT); categories.add(FAVORITES);
        // Kanal grubu sabit başlıklarla aynı adı taşısa bile ayrı gösterilir.
        for (String g : groups) categories.add(g.equals(RECENT) || g.equals(FAVORITES) || g.equals(ALL) ? g + " " : g);
        if (!picked || !categories.contains(category) && !category.equals(ALL)) {
            // Henüz bir şey izlenmediyse boş ekran yerine ilk kategori açılır.
            category = library.recents().isEmpty() && categories.size() > 2 ? categories.get(2) : RECENT;
        }
        int selected = categoryList.getSelectedItemPosition(), wanted = categories.indexOf(category);
        categoryRows.rows.clear();
        for (String c : categories) categoryRows.add(c, "");
        categoryRows.notifyDataSetChanged();
        if (wanted >= 0 && (selected < 0 || selected >= categories.size() || !categories.get(selected).equals(category))) categoryList.setSelection(wanted);
        fillGrid(false);
    }
    private void fillGrid(boolean top) {
        favorites = library.favorites();
        List<Library.Item> all = library.items();
        shown.clear();
        if (category.equals(ALL)) shown.addAll(all);
        else if (category.equals(FAVORITES)) { for (Library.Item i : all) if (favorites.contains(i.url)) shown.add(i); }
        else if (category.equals(RECENT)) {
            Map<String, Library.Item> byUrl = new HashMap<>();
            for (Library.Item i : all) if (!byUrl.containsKey(i.url)) byUrl.put(i.url, i);
            for (String u : library.recents()) if (byUrl.containsKey(u)) shown.add(byUrl.get(u));
        } else { for (Library.Item i : all) if (i.group.equals(category) || (i.group + " ").equals(category)) shown.add(i); }
        heading.setText(category.trim() + (shown.isEmpty() ? "" : "  (" + shown.size() + ")"));
        status.setText(library.tokens().isEmpty() ? "Telefon eşleşmedi" : "● Telefon eşleşmiş");
        emptyView.setText(!loaded ? "Kanallar yükleniyor…" : !shown.isEmpty() ? "" : all.isEmpty()
            ? "Henüz kanal yok.\nSparky Link'ten link veya M3U listesi gönder.\n(Çark simgesi → Telefon eşleştir)" : "Burada henüz kanal yok.");
        arrange();
        gridAdapter.notifyDataSetChanged();
        if (top) grid.setSelection(0);
        if (posterMode) {
            int at = top ? 0 : Math.max(0, Math.min(grid.getSelectedItemPosition(), shown.size() - 1));
            showHero(shown.get(at));
        }
    }
    void showHome() {
        boolean fromPlayer = screen == Screen.PLAYER;
        Library.Item last = fromPlayer ? player.current() : null;
        switchTo(Screen.HOME);
        reload();
        if (fromPlayer && !shown.isEmpty()) {
            grid.requestFocus();
            for (int i = 0; i < shown.size(); i++) if (last != null && shown.get(i).url.equals(last.url)) { grid.setSelection(i); break; }
        } else categoryList.requestFocus();
    }
    private void open(List<Library.Item> list, int at) {
        List<Library.Item> queue = new ArrayList<>(list);
        switchTo(Screen.PLAYER);
        player.play(queue, at);
    }
    /** Telefondaki "TV'de" bilgisi için oynayan kanalın adı. */
    void playing(String name) { playingName = name; }

    // ---------- Ayarlar ----------
    private void showAll() {
        category = ALL; picked = true;
        switchTo(Screen.HOME);
        reload();
        grid.setSelection(0);
        if (shown.isEmpty()) categoryList.requestFocus(); else grid.requestFocus();
    }
    private void showMenu(String title, Ui.Rows rows, int selected, Runnable back, AdapterView.OnItemClickListener click) {
        switchTo(Screen.MENU);
        menuBack = back;
        FrameLayout holder = (FrameLayout) menu;
        holder.removeAllViews(); holder.setBackgroundColor(Ui.BG);
        LinearLayout l = column(); l.setPadding(0, dp(30), 0, dp(20));
        TextView t = Ui.bold(this, title, 25); t.setPadding(dp(12), 0, 0, dp(14)); l.addView(t);
        menuList = Ui.list(this);
        menuList.setAdapter(rows);
        menuList.setOnItemClickListener(click);
        l.addView(menuList, new LinearLayout.LayoutParams(-1, 0, 1));
        holder.addView(l, new FrameLayout.LayoutParams(dp(640), -1, Gravity.CENTER_HORIZONTAL));
        menuList.requestFocus();
        menuList.setSelection(selected);
    }
    private static String qualityName(int q) { return q == 0 ? "Otomatik (en iyi)" : "En fazla " + q + "p"; }
    private void showSettings(int selected) {
        int quality = library.number("quality");
        int language = Math.max(0, Arrays.asList(PlayerScreen.LANGUAGES).indexOf(library.text("language", "")));
        Ui.Rows r = new Ui.Rows(this, 19);
        r.add("Tüm kanallar", String.valueOf(library.items().size()));
        r.add("Telefon eşleştir", "Kod göster");
        r.add("Görüntü", PlayerScreen.RESIZE[Math.min(library.number("resize"), 2)]);
        r.add("Varsayılan kalite", qualityName(quality));
        r.add("Ses dili", PlayerScreen.LANGUAGE_NAMES[language]);
        r.add("Açılışta son kanalı aç", library.number("resumeLast") == 1 ? "Açık" : "Kapalı");
        r.add("M3U listelerini yenile", "");
        r.add("Eklenen linkler ve listeler", String.valueOf(library.sources().size()));
        r.add("Eşleşmiş telefonları unut", String.valueOf(library.tokens().size()));
        r.add("Hakkında", "TMDB bildirimi");
        r.add("Ana ekrana dön", "");
        showMenu("Ayarlar", r, selected, this::showHome, (a, v, position, id) -> {
            if (position == 0) { showAll(); return; }
            int i = position - 1;
            if (i == 0) showPair();
            else if (i == 1) { library.setNumber("resize", (library.number("resize") + 1) % 3); showSettings(2); }
            else if (i == 2) {
                int at = 0;
                for (int k = 0; k < PlayerScreen.QUALITIES.length; k++) if (PlayerScreen.QUALITIES[k] == quality) at = k;
                library.setNumber("quality", PlayerScreen.QUALITIES[(at + 1) % PlayerScreen.QUALITIES.length]);
                showSettings(3);
            } else if (i == 3) { library.setText("language", PlayerScreen.LANGUAGES[(language + 1) % PlayerScreen.LANGUAGES.length]); showSettings(4); }
            else if (i == 4) { library.setNumber("resumeLast", 1 - library.number("resumeLast")); showSettings(5); }
            else if (i == 5) {
                toast("Listeler yenileniyor…");
                background.execute(() -> {
                    String result = library.refresh();
                    main.post(() -> { toast(result); if (screen == Screen.HOME) reload(); });
                });
            } else if (i == 6) showSources();
            else if (i == 7) confirm("Eşleşmiş tüm telefonlar unutulsun mu?", "Unut", () -> { library.forgetPhones(); showSettings(8); }, () -> showSettings(8));
            else if (i == 8) showAbout();
            else showHome();
        });
    }
    private void showAbout() {
        Ui.Rows r = new Ui.Rows(this, 19);
        r.add("‹ Ayarlara dön", "");
        showMenu("Hakkında", r, 0, () -> showSettings(9), (a, v, i, id) -> showSettings(9));
        TextView text = Ui.text(this, "Film ve dizi bilgileri ile afişler TMDB'den alınır; bilgiler telefondaki Sparky Browser'dan gelir.\n\n"
            + "This product uses the TMDB API but is not endorsed or certified by TMDB.", 17, Ui.DIM);
        text.setPadding(dp(12), 0, dp(12), dp(18));
        ((LinearLayout) ((FrameLayout) menu).getChildAt(0)).addView(text, 1);
    }
    private void showSources() {
        List<JSONObject> sources = library.sources();
        Ui.Rows r = new Ui.Rows(this, 19);
        for (JSONObject s : sources) r.add(s.optString("name"), s.optString("kind").equals("list") ? "Liste • " + s.optInt("count") + " kanal" : "Tek link");
        r.add("‹ Ayarlara dön", "");
        showMenu(sources.isEmpty() ? "Henüz link eklenmedi" : "Silmek için seç", r, 0, () -> showSettings(7), (a, v, i, id) -> {
            if (i >= sources.size()) { showSettings(7); return; }
            JSONObject s = sources.get(i);
            confirm("\"" + s.optString("name") + "\" silinsin mi?", "Sil", () -> {
                showSources();
                background.execute(() -> library.remove(s.optString("id")));
                // Silme bitince listeyi tazele.
                background.execute(() -> main.post(() -> { if (screen == Screen.MENU) showSources(); }));
            }, this::showSources);
        });
    }
    private void confirm(String question, String yes, Runnable action, Runnable cancel) {
        Ui.Rows r = new Ui.Rows(this, 19);
        r.add("Vazgeç", ""); r.add(yes, "");
        showMenu(question, r, 0, cancel, (a, v, i, id) -> { if (i == 1) action.run(); else cancel.run(); });
    }
}
