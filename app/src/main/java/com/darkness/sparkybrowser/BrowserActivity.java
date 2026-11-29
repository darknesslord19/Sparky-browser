package com.darkness.sparkybrowser;

import java.util.function.Consumer;
import android.app.Dialog;
import android.Manifest;
import android.app.ActivityManager;
import android.app.DownloadManager;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.speech.RecognizerIntent;
import android.util.Patterns;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.*;

/** Sekmeler, WebView ve ana ekran. */
abstract class BrowserActivity extends BaseActivity {
    private static final int REQ_FILE = 1, REQ_VOICE = 2;
    private static final String INCOGNITO = "incognito";
    /** Açık tarayıcı pencereleri; her tarayıcıdan en fazla bir tane. */
    static final Map<String, BrowserActivity> OPEN = new HashMap<>();

    static final class Tab {
        WebView web; String url = "", title = "Ev", offline; boolean incognito, desktop, editing; Bitmap thumb;
        /** Bellekten boşaltılan sekmenin geri yükleme bilgisi ve son kullanılma sırası. */
        Bundle state; long used;
        /** Sayfanın açtığı yeni pencere; açan sayfanın alan adı. */
        boolean popup; String opener;
        /** Açılmasına henüz karar verilmemiş pencere; sekme listesine eklenmez. */
        volatile boolean pending, asked, allowAll;
        /** Bu sekmede yakalanan medya adresleri. */
        final List<Media> media = new ArrayList<>();
        /** İçeriği sorgulanan adresler; yeni sayfada sıfırlanır. Yalnızca ana iş parçacığı. */
        final Set<String> checked = new HashSet<>();
        /** Medya için incelenen ağ isteği sayısı. */
        volatile int requests;
        /** Son sayfa isteğinin zamanı; bundan eski medya yeni sayfaya taşınmaz. */
        volatile long navigated;
    }
    static final class Media {
        final String url, key;
        String type, referer, agent;
        /** Hangi yöntemlerin gördüğü (MediaDetect bitleri). */
        int sources;
        /** Bu adresin en son istendiği an; yalnızca ana iş parçacığında güncellenir. */
        long time = System.currentTimeMillis();
        /** M3U8 incelemesinin sonucu; yalnızca ana iş parçacığında yazılır. */
        StreamInfo info; boolean checking;
        Media(String url, String type, String referer, String agent) { this.url = url; this.key = MediaDetect.key(url); this.type = type; this.referer = referer; this.agent = agent; }
        Media from(int source) { sources |= source; return this; }
    }

    protected Store store;
    protected JSONObject me;
    protected String myId;
    protected boolean multiProfile, locked, unlockedOnce;
    protected final List<Tab> tabs = new ArrayList<>();
    protected int current = 0;
    private FrameLayout root, content, fullHolder;
    protected LinearLayout page;
    private EditText address;
    private ProgressBar progress;
    private TextView engineBadge, tabCount;
    private ImageView lockIcon, micButton, snifferButton;
    private ValueCallback<Uri[]> fileCallback;
    private View fullView;
    private WebChromeClient.CustomViewCallback fullCallback;
    protected boolean picking;
    private String themeKey = "";

    abstract void showMenu();
    abstract void showTabs();
    abstract void showDialMenu();
    abstract void showLock();
    abstract void showPrivacy();
    abstract void showSniffer();
    abstract void showSitePanel(Tab t);
    abstract void showEngines();
    abstract void askDownload(Tab t, String url, String agent, String disposition, String mime, String referer);

    @Override protected void onCreate(Bundle state) {
        store = new Store(this);
        Uri data = getIntent().getData();
        myId = data == null || data.getLastPathSegment() == null ? "main" : data.getLastPathSegment();
        me = store.browser(myId);
        String key = me == null ? "system" : me.optString("theme", "system");
        th = Theme.of(this, key); themeKey = key;
        setTheme(th.dark ? R.style.AppTheme_Dark : R.style.AppTheme);
        super.onCreate(state);
        if (me == null) { toast("Bu tarayıcı silinmiş"); finishAndRemoveTask(); return; }
        multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
        OPEN.put(myId, this);
        purgeProfiles();
        unlockedOnce = state != null && state.getBoolean("unlocked");
        locked = me.has("pass") && !unlockedOnce;
        hookServiceWorker();
        buildUi();
        describeTask();
        refreshShortcutIcons();
        restoreTabs();
        openLink(getIntent());
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        // Yalnızca tema değişiminde kilidi koru.
        out.putBoolean("unlocked", isChangingConfigurations() && !locked);
    }
    /** Sabitlenmiş ana ekran simgelerini yeni ikon setine bir kez geçirir. */
    private void refreshShortcutIcons() {
        if (store.flag("icons_v2", false)) return;
        JSONArray all = store.browsers();
        for (int i = 0; i < all.length(); i++) {
            try { Shortcuts.update(this, all.optJSONObject(i)); } catch (IllegalArgumentException | IllegalStateException ignored) {}
        }
        store.setFlag("icons_v2", true);
    }
    void refreshEngine() { engineBadge.setText(engineName().substring(0, 1)); }
    private boolean alive() { return me != null && OPEN.get(myId) == this; }

    @Override protected void onResume() {
        super.onResume();
        if (!alive()) return;
        JSONObject fresh = store.browser(myId);
        if (fresh == null) { finishAndRemoveTask(); return; }
        me = fresh;
        store.setActive(myId);
        if (!me.optString("theme", "system").equals(themeKey)) { saveTabs(); recreate(); return; }
        refreshEngine();
        describeTask();
        applySettings();
        if (store.flag("adblock", true)) AdBlock.refresh(this, false, null);
        if (locked) showLock();
        WebView w = tabs.get(current).web;
        if (w != null) w.onResume();
    }
    @Override protected void onPause() {
        if (alive() && !tabs.isEmpty()) {
            saveTabs();
            if (tabs.get(current).web != null) tabs.get(current).web.onPause();
        }
        super.onPause();
    }
    @Override protected void onStop() {
        super.onStop();
        if (!alive() || isChangingConfigurations()) return;
        if (store.flag("vanish", false) && isFinishing()) burn(true, true, false, true, true);
        if (me.has("pass") && !picking && fileCallback == null) { closeSheets(); locked = true; page.setVisibility(View.INVISIBLE); }
    }
    void lockNow() {
        if (me == null || !me.has("pass")) return;
        closeSheets(); locked = true; page.setVisibility(View.INVISIBLE); // onResume kilit ekranını açar
    }
    @Override protected void onDestroy() {
        closeSheets();
        for (Tab t : new ArrayList<>(held)) discardPopup(t);
        for (Tab t : tabs) if (t.web != null) { detach(t.web); t.web.destroy(); }
        if (OPEN.get(myId) == this) OPEN.remove(myId);
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (alive()) openLink(i); }
    private void openLink(Intent i) {
        String link = i.getStringExtra("link");
        if (link != null && isWeb(link)) { i.removeExtra("link"); addTab(link, false); }
    }
    static boolean isWeb(String u) { return u.startsWith("http://") || u.startsWith("https://"); }

    /** Son uygulamalar ekranında tarayıcının kendi adı ve ikonu görünür. */
    void describeTask() {
        setTitle(me.optString("name"));
        setTaskDescription(new ActivityManager.TaskDescription(me.optString("name"), Avatar.rounded(this, me, 192), th.bg | 0xFF000000));
    }

    // ---------- Arayüz ----------
    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(th.bg);
        page = column();

        LinearLayout top = line(); top.setPadding(dp(12), dp(6), dp(6), dp(6));
        engineBadge = bold(engineName().substring(0, 1), 22);
        engineBadge.setTextColor(Theme.ACCENT); engineBadge.setGravity(Gravity.CENTER);
        engineBadge.setContentDescription("Arama motoru");
        engineBadge.setOnClickListener(v -> showEngines());
        top.addView(engineBadge, lp(dp(32), dp(48), 0));
        lockIcon = icon(R.drawable.i_lock, th.text); lockIcon.setPadding(dp(5), dp(13), dp(5), dp(13)); lockIcon.setVisibility(View.GONE);
        lockIcon.setContentDescription("Site bilgisi ve izinler");
        lockIcon.setOnClickListener(v -> showSitePanel(tab()));
        top.addView(lockIcon, lp(dp(32), dp(48), 0));
        address = new EditText(this);
        address.setHint("Web adresini arayın veya yazın");
        address.setHintTextColor(th.dim); address.setTextColor(th.text); address.setTextSize(16);
        address.setSingleLine(true); address.setSelectAllOnFocus(true); address.setBackground(null);
        address.setInputType(PLAIN | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        address.setPadding(dp(8), 0, dp(4), 0);
        address.setOnFocusChangeListener((v, focus) -> {
            if (focus) { if (onPage()) address.setText(tab().url); address.post(address::selectAll); }
            else refreshBar();
        });
        address.setOnEditorActionListener((v, a, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            go(address.getText().toString()); return true;
        });
        top.addView(address, lp(0, dp(48), 1));
        micButton = iconButton(R.drawable.i_mic, "Sesle ara", v -> voice());
        top.addView(micButton, lp(dp(46), dp(46), 0));
        snifferButton = iconButton(R.drawable.i_sniffer, "Media Sniffer", v -> showSniffer());
        snifferButton.setVisibility(View.GONE);
        top.addView(snifferButton, lp(dp(46), dp(46), 0));
        top.addView(iconButton(R.drawable.i_shield, "Reklam engelleme", v -> showPrivacy()), lp(dp(46), dp(46), 0));
        page.addView(top);
        page.addView(divider());

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(Theme.ACCENT));
        progress.setVisibility(View.INVISIBLE);
        page.addView(progress, lp(-1, dp(2), 0));
        content = new FrameLayout(this);
        page.addView(content, lp(-1, 0, 1));
        page.addView(divider());

        LinearLayout bottom = line();
        bottom.addView(iconButton(R.drawable.i_home, "Ana sayfa", v -> showHome()), lp(0, dp(56), 1));
        bottom.addView(iconButton(R.drawable.i_search, "Ara", v -> {
            address.requestFocus(); address.selectAll();
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(address, 0);
        }), lp(0, dp(56), 1));
        bottom.addView(iconButton(R.drawable.i_plus, "Yeni sekme", v -> addTab("", false)), lp(0, dp(56), 1));
        FrameLayout tf = new FrameLayout(this);
        tf.addView(icon(R.drawable.i_tabs, th.text), new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));
        tabCount = bold("1", 12); tabCount.setGravity(Gravity.CENTER);
        tf.addView(tabCount, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));
        tf.setContentDescription("Sekmeler");
        tf.setOnClickListener(v -> { capture(); showTabs(); });
        bottom.addView(tf, lp(0, dp(56), 1));
        bottom.addView(iconButton(R.drawable.i_menu, "Menü", v -> showMenu()), lp(0, dp(56), 1));
        page.addView(bottom);
        if (locked) page.setVisibility(View.INVISIBLE);

        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        fullHolder = new FrameLayout(this);
        fullHolder.setBackgroundColor(Color.BLACK); fullHolder.setVisibility(View.GONE);
        root.addView(fullHolder, new FrameLayout.LayoutParams(-1, -1));
        getWindow().setStatusBarColor(th.bg);
        getWindow().setNavigationBarColor(th.bg);
        if (!th.dark) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
        // Android 15 kenardan kenara ekran: sistem çubukları ve klavye için boşluk.
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
                page.setPadding(i.left, i.top, i.right, i.bottom);
                return in;
            });
        }
        setContentView(root);
    }

    // ---------- Sekmeler ----------
    Tab tab() { return tabs.get(current); }
    boolean onPage() { return tab().web != null && tab().web.getParent() != null; }
    private static void detach(View v) { if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v); }
    private void show(View v) { content.removeAllViews(); detach(v); content.addView(v, new FrameLayout.LayoutParams(-1, -1)); }
    /** Sekme listesi için küçük ekran görüntüsü. */
    void capture() {
        View v = content.getChildAt(0);
        if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0) return;
        float scale = 360f / v.getWidth();
        int h = Math.min(Math.round(v.getHeight() * scale), 440);
        Bitmap b = Bitmap.createBitmap(360, Math.max(h, 1), Bitmap.Config.RGB_565);
        Canvas c = new Canvas(b);
        c.drawColor(th.bg);
        c.scale(scale, scale);
        c.translate(-v.getScrollX(), -v.getScrollY());
        v.draw(c);
        tab().thumb = b;
    }
    void addTab(String url, boolean incognito) {
        if (incognito && !multiProfile) { toast("Telefonundaki WebView gizli sekmeyi ayıramıyor. WebView'i güncelle."); return; }
        if (!tabs.isEmpty()) capture();
        Tab t = new Tab(); t.incognito = incognito; t.url = url == null ? "" : url;
        if (incognito) t.title = "Gizli Sekme";
        tabs.add(t); select(tabs.size() - 1);
    }
    void select(int i) {
        if (current < tabs.size() && tabs.get(current).web != null) tabs.get(current).web.onPause();
        current = Math.max(0, Math.min(i, tabs.size() - 1));
        tabCount.setText(String.valueOf(tabs.size()));
        Tab t = tab();
        if (t.url.isEmpty()) { showHome(); return; }
        if (t.web == null) {
            t.web = createWeb(t);
            Bundle saved = t.state; t.state = null;
            if (saved != null) siteRules(t, t.web, t.url);
            if (saved == null || t.web.restoreState(saved) == null) load(t);
        }
        show(t.web); t.web.onResume();
        t.used = ++useCounter;
        trimTabs();
        refreshBar(); progress.setVisibility(View.INVISIBLE);
    }
    private static final int REQ_SITE_PERMISSION = 61;
    private Consumer<Boolean> permissionWaiting;
    private boolean anyIsEnough;
    private Dialog sitePermission(Tab t, Uri origin, List<String> kinds, String what, String[] system, boolean any, Consumer<Boolean> answer) {
        String asker = origin.getHost(), top = hostOf(t.url);
        if (asker == null || !"https".equals(origin.getScheme()) || !isShown(t) || locked || t.pending || isFinishing()) { answer.accept(false); return null; }
        boolean allowed = asker.equals(top);
        for (String k : kinds) {
            if (sitePref(k, top).equals("block") || sitePref(k, asker).equals("block")) { answer.accept(false); return null; }
            allowed &= sitePref(k, top).equals("allow");
        }
        // Gömülü başka bir adres, ana siteye verilen izni kullanamaz; her zaman sorulur.
        if (allowed) { systemPermission(system, any, answer); return null; }
        boolean[] chose = {false};
        return ask().withHandle().setTitle("Site izni")
            .setMessage(asker + " " + what + " kullanmak istiyor." + (asker.equals(top) ? "" : "\n(" + top + " sayfasına gömülü)"))
            .setNegativeButton("Engelle", null)
            .setPositiveButton("İzin ver", (d, w) -> { chose[0] = true; systemPermission(system, any, answer); })
            .onClose(() -> { if (!chose[0]) answer.accept(false); })
            .show();
    }
    private boolean granted(String permission) { return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }
    private void systemPermission(String[] wanted, boolean any, Consumer<Boolean> answer) {
        int have = 0;
        for (String p : wanted) if (granted(p)) have++;
        if (have == wanted.length || any && have > 0) { answer.accept(true); return; }
        if (permissionWaiting != null) { answer.accept(false); return; }
        permissionWaiting = answer; anyIsEnough = any;
        requestPermissions(wanted, REQ_SITE_PERMISSION);
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQ_SITE_PERMISSION || permissionWaiting == null) return;
        int have = 0;
        for (int r : results) if (r == PackageManager.PERMISSION_GRANTED) have++;
        boolean ok = results.length > 0 && (have == results.length || anyIsEnough && have > 0);
        Consumer<Boolean> answer = permissionWaiting;
        permissionWaiting = null;
        if (!ok) toast("Android izni verilmedi. Telefon ayarlarından açabilirsin.");
        answer.accept(ok);
    }
    private final List<Tab> held = new ArrayList<>();
    private boolean askingPopup;
    private static boolean sameSite(String a, String b) {
        return a != null && b != null && !b.isEmpty() && Filters.site(a.toLowerCase(Locale.ROOT)).equals(Filters.site(b.toLowerCase(Locale.ROOT)));
    }
    private void showPopup(Tab n) {
        if (!held.remove(n) || n.web == null) return;
        tabs.add(n); select(tabs.size() - 1);
    }
    private void discardPopup(Tab n) {
        if (!held.remove(n) || n.web == null) return;
        detach(n.web); n.web.destroy(); n.web = null;
    }
    private void askPopup(Tab n, String url) {
        if (!held.contains(n)) return;
        // Aynı anda tek soru gösterilir; üst üste gelen pencereler engellenir.
        if (askingPopup || locked || isFinishing()) { discardPopup(n); return; }
        askingPopup = true;
        boolean[] allowed = {false};
        ask().withHandle().setTitle("Açılır pencere engellendi")
            .setMessage("Bu sayfa şu adresi açmak istedi: " + hostOf(url))
            .setNegativeButton("Yine de aç", (d, w) -> {
                if (n.web == null) return;
                allowed[0] = true; n.pending = false; n.url = url;
                siteRules(n, n.web, url);
                showPopup(n);
                n.web.loadUrl(url);
            })
            .setPositiveButton("Engelle", null)
            .onClose(() -> { askingPopup = false; if (!allowed[0]) discardPopup(n); })
            .show();
    }
    private static final int LIVE_TABS = 5;
    private long useCounter;
    /** Bellek ve işlemci için en eski arka plan sekmeleri boşaltılır; açılınca geri yüklenir. */
    private void trimTabs() {
        while (true) {
            int live = 0; Tab oldest = null;
            for (int i = 0; i < tabs.size(); i++) {
                Tab t = tabs.get(i);
                if (t.web == null) continue;
                live++;
                if (i != current && t.offline == null && !t.editing && !t.popup && (oldest == null || t.used < oldest.used)) oldest = t;
            }
            if (live <= LIVE_TABS || oldest == null) return;
            Bundle b = new Bundle();
            oldest.state = oldest.web.saveState(b) == null ? null : b;
            detach(oldest.web); oldest.web.destroy(); oldest.web = null;
        }
    }
    private static String hostOf(String url) { String h = Uri.parse(url).getHost(); return h == null ? "" : h; }
    private boolean adsOn(String pageHost) {
        String site = sitePref("ads", pageHost);
        return site.equals("block") || !site.equals("allow") && store.flag("adblock", true);
    }

    // ---------- Siteye özel ayarlar ----------
    /** "" varsayılan demektir. Her tarayıcının ayarı ayrıdır. */
    String sitePref(String name, String host) {
        String v = store.text("site_" + myId + "_" + name + "_" + host, null);
        if (v != null) return v;
        // Önceki sürümün aç/kapat ayarları korunur.
        if (name.equals("ads") && store.flag("noads_" + host, false)) return "allow";
        if (name.equals("js") && store.flag("nojs_" + host, false)) return "block";
        if (name.equals("cookies") && store.flag("cookie3_" + host, false)) return "allow";
        return "";
    }
    void setSitePref(String name, String host, String value) { store.setText("site_" + myId + "_" + name + "_" + host, value); }
    private static WebResourceResponse nothing() {
        return new WebResourceResponse("text/plain", "utf-8", new java.io.ByteArrayInputStream(new byte[0]));
    }
    /** Gezinmeden önce o siteye ait ayarları uygular. */
    void siteRules(Tab t, WebView w, String url) {
        String host = hostOf(url);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(t.offline == null && !sitePref("js", host).equals("block"));
        cookies(t.incognito).setAcceptThirdPartyCookies(w, sitePref("cookies", host).equals("allow"));
        String images = sitePref("images", host);
        s.setLoadsImagesAutomatically(images.equals("allow") || !images.equals("block") && !store.flag("noimg", false));
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) {
            String sound = sitePref("audio", host);
            WebViewCompat.setAudioMuted(w, sound.equals("block") || !sound.equals("allow") && store.flag("mute", false));
        }
        String device = sitePref("device", host);
        boolean desktop = device.equals("desktop") || device.isEmpty() && t.desktop;
        String before = s.getUserAgentString();
        applyAgent(w, desktop);
        if (!s.getUserAgentString().equals(before)) s.setUseWideViewPort(true);
    }
    private void load(Tab t) {
        siteRules(t, t.web, t.url);
        t.web.loadUrl(t.offline != null ? Uri.fromFile(new File(t.offline)).toString() : t.url);
    }
    private void remember(Tab t) {
        if (t.incognito || t.url.isEmpty() || t.offline != null || !store.flag("recovery", true)) return;
        JSONArray a = store.list("closed_" + myId), out = new JSONArray().put(Store.obj("url", t.url, "title", t.title));
        for (int i = 0; i < a.length() && out.length() < 20; i++) out.put(a.opt(i));
        store.save("closed_" + myId, out);
    }
    void closeTab(int i) {
        Tab t = tabs.remove(i);
        remember(t);
        content.removeAllViews();
        if (t.web != null) t.web.destroy();
        if (t.incognito) clearIncognitoIfUnused();
        if (i < current) current--;
        if (tabs.isEmpty()) { current = 0; addTab("", false); } else select(current);
    }
    void closeAllTabs() {
        for (Tab t : tabs) { remember(t); if (t.web != null) { detach(t.web); t.web.destroy(); } }
        tabs.clear(); current = 0; clearIncognitoIfUnused();
        addTab("", false);
    }
    private void clearIncognitoIfUnused() {
        if (!multiProfile) return;
        for (BrowserActivity a : OPEN.values()) for (Tab t : a.tabs) if (t.incognito) return;
        wipe(ProfileStore.getInstance().getOrCreateProfile(INCOGNITO));
    }
    void saveTabs() {
        JSONArray a = new JSONArray(); int active = 0;
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            if (t.incognito || t.offline != null) continue;
            if (i == current) active = a.length();
            a.put(Store.obj("url", t.url, "title", t.title));
        }
        if (a.length() > 0) Store.set(a.optJSONObject(active), "active", true);
        store.save("tabs_" + myId, a);
    }
    private void restoreTabs() {
        clearIncognitoIfUnused();
        JSONArray a = store.list("tabs_" + myId); int active = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            Tab t = new Tab(); t.url = o.optString("url"); t.title = o.optString("title"); tabs.add(t);
            if (o.optBoolean("active")) active = i;
        }
        if (tabs.isEmpty()) tabs.add(new Tab());
        select(active);
    }

    // ---------- Profil ve veri ----------
    private String profileName(boolean incognito) {
        if (incognito) return INCOGNITO;
        return myId.equals("main") ? Profile.DEFAULT_PROFILE_NAME : myId;
    }
    CookieManager cookies(boolean incognito) {
        return multiProfile ? ProfileStore.getInstance().getOrCreateProfile(profileName(incognito)).getCookieManager() : CookieManager.getInstance();
    }
    private static void wipe(Profile p) {
        p.getCookieManager().removeAllCookies(null); p.getWebStorage().deleteAllData(); p.getGeolocationPermissions().clearAll();
    }
    /** Bellekte yüklü profil hemen silinemez; o durumda sonraki açılışta yeniden denenir. */
    void purgeProfiles() {
        if (!multiProfile) return;
        JSONArray q = store.list("purge"), left = new JSONArray();
        for (int i = 0; i < q.length(); i++) {
            try { ProfileStore.getInstance().deleteProfile(q.optString(i)); }
            catch (IllegalStateException e) { left.put(q.optString(i)); }
        }
        store.save("purge", left);
    }
    /** Seçilen verileri bu tarayıcıdan siler. */
    void burn(boolean history, boolean permissions, boolean closeTabs, boolean cookie, boolean storage) {
        Profile p = multiProfile ? ProfileStore.getInstance().getOrCreateProfile(profileName(false)) : null;
        if (permissions) (p != null ? p.getGeolocationPermissions() : GeolocationPermissions.getInstance()).clearAll();
        if (cookie) { CookieManager c = cookies(false); c.removeAllCookies(null); c.flush(); }
        if (storage) {
            (p != null ? p.getWebStorage() : WebStorage.getInstance()).deleteAllData();
            WebView temp = new WebView(this);
            if (multiProfile) WebViewCompat.setProfile(temp, profileName(false));
            temp.clearCache(true); temp.destroy();
        }
        if (history) {
            store.save("hist_" + myId, new JSONArray()); store.save("closed_" + myId, new JSONArray());
            for (Tab t : tabs) if (t.web != null && !t.incognito) t.web.clearHistory();
        }
        if (closeTabs) { closeAllTabs(); store.save("closed_" + myId, new JSONArray()); saveTabs(); }
        else if (isFinishing() && history) store.save("tabs_" + myId, new JSONArray());
    }

    // ---------- WebView ----------
    private WebView createWeb(Tab t) {
        WebView w = new WebView(this);
        // Profil, WebView başka bir işte kullanılmadan önce atanmalı.
        if (multiProfile) WebViewCompat.setProfile(w, profileName(t.incognito));
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(t.offline == null); s.setDomStorageEnabled(true);
        s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true);
        // Dosya erişimi yalnızca kendi kaydettiğimiz, JavaScript'i kapalı çevrimdışı sayfalar için.
        s.setAllowFileAccess(t.offline != null); s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(true);
        applyAgent(w, t.desktop);
        applySettings(w);
        hookPage(t, w);
        // Ayrı profil varsa gizli sekmelerin service worker'ı da kendi listesine yazılır.
        if (t.incognito && multiProfile) hookServiceWorker(true);
        hookAds(t, w);
        if (Build.VERSION.SDK_INT >= 26) w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true);
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                // Bekleyen pencere başka bir uygulamayı kendiliğinden açamaz.
                if (t.pending && !isWeb(u)) return true;
                if (r.isForMainFrame() && isWeb(u) && t.offline == null) siteRules(t, v, u);
                if (isWeb(u)) {
                    if (t.offline != null) { if (r.hasGesture()) addTab(u, false); return true; }
                    return false;
                }
                if (r.hasGesture() && r.isForMainFrame()) openExternal(u, hostOf(t.url));
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                t.requests++;
                if (r.isForMainFrame()) t.navigated = System.currentTimeMillis();
                sniff(t, r.getUrl().toString(), r.getRequestHeaders(), MediaDetect.NETWORK);
                String host = r.getUrl().getHost();
                if (r.isForMainFrame()) {
                    if (t.pending && isWeb(r.getUrl().toString())) {
                        boolean ad = adsOn(t.opener) && AdBlock.blockedPopup(host);
                        if (t.allowAll || !ad && !t.asked && sameSite(host, t.opener)) {
                            // Sitenin kendi penceresi sormadan açılır.
                            t.pending = false;
                            String target = r.getUrl().toString();
                            runOnUiThread(() -> { if (t.web != null) { siteRules(t, t.web, target); showPopup(t); } });
                        } else {
                            // Karar verilene kadar sayfa yüklenmez.
                            String wanted = r.getUrl().toString();
                            if (!t.asked) { t.asked = true; runOnUiThread(() -> askPopup(t, wanted)); }
                            return nothing();
                        }
                    }
                } else {
                    String page = hostOf(t.url);
                    if (adsOn(page) && AdBlock.blocked(host, page)) return nothing();
                    String url = r.getUrl().toString();
                    Map<String, String> headers = r.getRequestHeaders();
                    if (r.getMethod().equals("GET") && MediaDetect.worthChecking(url, header(headers, "Accept"))) {
                        Media candidate = new Media(url, "LINK", header(headers, "Referer"), header(headers, "User-Agent")).from(MediaDetect.NETWORK);
                        runOnUiThread(() -> verify(t, candidate));
                    }
                }
                return null;
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap f) {
                // İndirme gibi sayfayı değiştirmeyen istekler buraya gelmez, liste korunur.
                long since = t.navigated;
                t.media.removeIf(m -> m.time < since);
                t.checked.clear();
                t.editing = false; update(t, url);
            }
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) { update(t, url); }
            @Override public void onPageFinished(WebView v, String url) {
                if (store.flag("zoomalways", false) && t.offline == null)
                    v.evaluateJavascript("(function(){var m=document.querySelector('meta[name=viewport]');if(m)m.content='width=device-width,initial-scale=1,maximum-scale=10,user-scalable=yes';})()", null);
                if (!t.incognito && !t.pending && isWeb(url)) addHistory(url, v.getTitle());
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                if (t.web == v) { detach(v); t.web = null; v.destroy(); if (tabs.get(current) == t) showHome(); toast("Sayfa çöktü."); }
                return true;
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) {
                if (!isShown(t)) return;
                progress.setProgress(p); progress.setVisibility(p < 100 ? View.VISIBLE : View.INVISIBLE);
            }
            @Override public void onReceivedTitle(WebView v, String title) { t.title = title; if (isShown(t)) refreshBar(); }
            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message result) {
                String rule = sitePref("popup", hostOf(t.url));
                if (!gesture || rule.equals("block") || !rule.equals("allow") && store.flag("popups", false)) return false;
                Tab n = new Tab(); n.incognito = t.incognito; n.url = "about:blank"; n.title = "Yeni Sekme";
                n.popup = true; n.opener = hostOf(t.url);
                n.pending = true; n.allowAll = rule.equals("allow");
                n.web = createWeb(n);
                held.add(n);
                // Hiçbir adrese gitmeyen boş pencereler temizlenir.
                v.postDelayed(() -> { if (n.pending && !n.asked) discardPopup(n); }, 15000);
                ((WebView.WebViewTransport) result.obj).setWebView(n.web);
                result.sendToTarget();
                return true;
            }
            @Override public void onCloseWindow(WebView v) {
                if (held.contains(t)) { v.post(() -> discardPopup(t)); return; }
                int i = tabs.indexOf(t); if (i >= 0) closeTab(i);
            }
            private Dialog capturePrompt, locationPrompt;
            private boolean[] captureDone;
            @Override public void onPermissionRequest(PermissionRequest request) {
                List<String> kinds = new ArrayList<>(), resources = new ArrayList<>(), android = new ArrayList<>();
                for (String res : request.getResources()) {
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) {
                        kinds.add("camera"); resources.add(res); android.add(Manifest.permission.CAMERA);
                    } else if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) {
                        kinds.add("mic"); resources.add(res); android.add(Manifest.permission.RECORD_AUDIO);
                    }
                }
                boolean[] done = {false};
                captureDone = done;
                Consumer<Boolean> answer = yes -> {
                    if (done[0]) return;
                    done[0] = true;
                    if (yes) request.grant(resources.toArray(new String[0])); else request.deny();
                };
                if (kinds.isEmpty()) { answer.accept(false); return; }
                String what = kinds.size() > 1 ? "kamerayı ve mikrofonu" : kinds.get(0).equals("camera") ? "kamerayı" : "mikrofonu";
                capturePrompt = sitePermission(t, request.getOrigin(), kinds, what, android.toArray(new String[0]), false, answer);
            }
            @Override public void onPermissionRequestCanceled(PermissionRequest request) {
                if (captureDone != null) captureDone[0] = true;
                if (capturePrompt != null) capturePrompt.dismiss();
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                boolean[] done = {false};
                // İzin saklanmaz; karar her seferinde site ayarından okunur.
                Consumer<Boolean> answer = yes -> { if (!done[0]) { done[0] = true; callback.invoke(origin, yes, false); } };
                locationPrompt = sitePermission(t, Uri.parse(origin), Collections.singletonList("location"), "konumunu",
                    new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}, true, answer);
            }
            @Override public void onGeolocationPermissionsHidePrompt() { if (locationPrompt != null) locationPrompt.dismiss(); }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try { startActivityForResult(params.createIntent(), REQ_FILE); }
                catch (ActivityNotFoundException e) { fileCallback = null; return false; }
                return true;
            }
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (fullView != null) { cb.onCustomViewHidden(); return; }
                fullView = view; fullCallback = cb;
                fullHolder.addView(view, new FrameLayout.LayoutParams(-1, -1));
                fullHolder.setVisibility(View.VISIBLE);
                oldFlags = getWindow().getDecorView().getSystemUiVisibility();
                getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                if (store.flag("landscape", false)) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            }
            @Override public void onHideCustomView() { exitFull(); }
            @Override public boolean onJsAlert(WebView v, String url, String text, JsResult r) { return jsDialog(url, text, r, false); }
            @Override public boolean onJsConfirm(WebView v, String url, String text, JsResult r) { return jsDialog(url, text, r, true); }
            @Override public boolean onJsBeforeUnload(WebView v, String url, String text, JsResult r) {
                return jsDialog(url, "Sayfadan ayrılınsın mı? Kaydedilmemiş değişiklikler kaybolabilir.", r, true);
            }
            @Override public boolean onJsPrompt(WebView v, String url, String text, String value, JsPromptResult r) {
                if (isFinishing()) { r.cancel(); return true; }
                EditText input = field("", value == null ? "" : value, PLAIN);
                boolean[] done = {false};
                ask().setTitle(siteName(url)).setMessage(text).setView(form(input))
                    .setPositiveButton("Tamam", (d, i) -> { done[0] = true; r.confirm(input.getText().toString()); })
                    .setNegativeButton("Vazgeç", null).onClose(() -> { if (!done[0]) r.cancel(); }).show();
                return true;
            }
        });
        w.setDownloadListener((url, agent, disposition, mime, len) -> {
            String page = t.pending && t.opener != null ? t.opener : hostOf(t.url);
            if (sitePref("download", page).equals("block")) { toast("Bu sitede indirme engelli"); return; }
            askDownload(t, url, agent, disposition, mime, t.url);
        });
        w.setOnLongClickListener(v -> {
            WebView.HitTestResult h = w.getHitTestResult();
            String link = h.getExtra();
            if (link == null || !isWeb(link)) return false;
            ask().setTitle(link).setItems(new String[]{"Yeni sekmede aç", "Gizli sekmede aç", "Bağlantıyı kopyala", "İndir"}, (d, i) -> {
                if (i == 2) copy(link);
                else if (i == 3) askDownload(t, link, w.getSettings().getUserAgentString(), null, null, t.url);
                else addTab(link, i == 1 || t.incognito);
            }).show();
            return true;
        });
        return w;
    }
    private String siteName(String url) {
        String host = url == null ? null : Uri.parse(url).getHost();
        return host == null ? "Sayfa mesajı" : host + " diyor ki";
    }
    private boolean jsDialog(String url, String text, JsResult r, boolean choice) {
        if (isFinishing()) { r.cancel(); return true; }
        boolean[] done = {false};
        Pop p = ask().setTitle(siteName(url)).setMessage(text)
            .setPositiveButton("Tamam", (d, i) -> { done[0] = true; r.confirm(); })
            .onClose(() -> { if (!done[0]) r.cancel(); });
        if (choice) p.setNegativeButton("Vazgeç", null);
        p.show();
        return true;
    }
    private int oldFlags;
    private void update(Tab t, String url) {
        if (!isWeb(url) || t.offline != null) return;
        t.url = url;
        if (isShown(t)) refreshBar();
    }
    /** Sayfada kilit + başlık, ana ekranda arama kutusu gösterilir. */
    void refreshBar() {
        if (address == null || tabs.isEmpty()) return;
        boolean page = onPage();
        Tab t = tab();
        engineBadge.setVisibility(page ? View.GONE : View.VISIBLE);
        lockIcon.setVisibility(page ? View.VISIBLE : View.GONE);
        lockIcon.setImageResource(t.offline != null ? R.drawable.i_offline : t.url.startsWith("https://") ? R.drawable.i_lock : R.drawable.i_globe);
        lockIcon.setContentDescription(t.url.startsWith("https://") ? "HTTPS bağlantısı" : "Şifresiz veya yerel sayfa");
        micButton.setVisibility(page ? View.GONE : View.VISIBLE);
        snifferButton.setVisibility(page ? View.VISIBLE : View.GONE);
        snifferButton.setImageTintList(ColorStateList.valueOf(t.media.isEmpty() ? th.text : Theme.ACCENT));
        if (!address.hasFocus()) address.setText(!page ? "" : t.title == null || t.title.isEmpty() || t.title.equals("Ev") ? t.url : t.title);
    }
    private static String header(Map<String, String> headers, String name) {
        for (Map.Entry<String, String> h : headers.entrySet()) if (h.getKey().equalsIgnoreCase(name)) return h.getValue();
        return null;
    }
    private void sniff(Tab t, String url, Map<String, String> headers, int source) {
        if (!isWeb(url)) return;
        String type = MediaDetect.typeFromUrl(url);
        if (type == null) return;
        Media m = new Media(url, type, header(headers, "Referer"), header(headers, "User-Agent")).from(source);
        runOnUiThread(() -> addMedia(t, m));
    }
    private static final java.util.concurrent.ExecutorService CHECKS = java.util.concurrent.Executors.newFixedThreadPool(2);
    private static final int MAX_CHECKS = 20;
    private final android.os.Handler later = new android.os.Handler(android.os.Looper.getMainLooper());
    /**
     * Uzantısız adresin içeriğine bakar. Sayfanın kendi isteği önce gitsin ve betik sonucu
     * bildirebilsin diye kısa süre beklenir. Gizli sekmede ek istek yapılmaz.
     */
    private void verify(Tab t, Media candidate) {
        if (t.incognito || t.offline != null || t.pending) return;
        long page = t.navigated;
        later.postDelayed(() -> {
            if (isDestroyed() || page != t.navigated || t.checked.size() >= MAX_CHECKS) return;
            Media known = listed(t, candidate.key);
            if (known != null && (known.type.equals("M3U8") || known.type.equals("MPD"))) { known.sources |= candidate.sources; return; }
            if (!t.checked.add(candidate.key)) return;
            CHECKS.execute(() -> {
                MediaDetect.Checked result = MediaDetect.check(candidate.url, candidate.referer, candidate.agent);
                if (result == null) return;
                runOnUiThread(() -> {
                    if (isDestroyed() || page != t.navigated) return;
                    // Yönlendirmenin vardığı adres listedeyse aynı yayın ikinci kez eklenmez.
                    Media target = listed(t, MediaDetect.key(result.finalUrl));
                    if (target != null && !target.key.equals(candidate.key)) { target.sources |= candidate.sources; return; }
                    addMedia(t, new Media(candidate.url, result.type, candidate.referer, candidate.agent)
                        .from(candidate.sources | MediaDetect.VERIFIED));
                });
            });
        }, 1500);
    }
    private static Media listed(Tab t, String key) {
        for (Media m : t.media) if (m.key.equals(key)) return m;
        return null;
    }
    private void addMedia(Tab t, Media m) {
        for (int i = 0; i < t.media.size(); i++) {
            Media old = t.media.get(i);
            if (!old.key.equals(m.key)) continue;
            // İki yöntemin bilgisi birleşir. Ağ isteğinin başlığı, betiğin tahmininden doğrudur.
            old.type = MediaDetect.merge(old.type, m.type);
            if (m.referer != null && (old.referer == null || (m.sources & MediaDetect.NETWORK) != 0)) old.referer = m.referer;
            if (old.agent == null) old.agent = m.agent;
            old.sources |= m.sources;
            // Yeniden istenen adres (tekrar oynatılan video) yeniden en yeni sayılır.
            old.time = Math.max(old.time, m.time);
            if (i > 0) { t.media.remove(i); t.media.add(0, old); }
            return;
        }
        t.media.add(0, m);
        if (t.media.size() > 60) {
            // Dolunca önce en eski tekil dosya atılır; oynatma listeleri (ana link) korunur.
            int drop = t.media.size() - 1;
            while (drop > 0 && t.media.get(drop).type.matches("M3U8|MPD")) drop--;
            t.media.remove(drop > 0 ? drop : t.media.size() - 1);
        }
        if (isShown(t)) snifferButton.setImageTintList(ColorStateList.valueOf(Theme.ACCENT));
    }
    private String snifferScript, adScript;
    private String asset(String name) {
        try (java.io.InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096]; int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (java.io.IOException e) { return null; }
    }
    /** Sayfadaki reklam kutularını ve sponsorlu sonuçları gizleyen betik. */
    private void hookAds(Tab t, WebView w) {
        if (!pageHookSupported() || t.offline != null) return;
        if (adScript == null) adScript = asset("ads.js");
        if (adScript == null) return;
        Set<String> all = Collections.singleton("*");
        WebViewCompat.addWebMessageListener(w, "sparkyAds", all, (view, message, origin, mainFrame, reply) -> {
            String host = origin.getHost() == null ? "" : origin.getHost();
            JSONObject o = Store.obj("on", adsOn(hostOf(t.url)));
            if (o.optBoolean("on")) Store.set(o, "hide", new JSONArray(AdBlock.selectors(host)));
            reply.postMessage(o.toString());
        });
        WebViewCompat.addDocumentStartJavaScript(w, adScript, all);
    }
    static boolean pageHookSupported() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER);
    }
    /** İkinci yakalama yolu: tüm çerçevelerde çalışan betik. Gelen mesajlar güvenilmez veri sayılır. */
    private void hookPage(Tab t, WebView w) {
        if (!pageHookSupported() || t.offline != null) return;
        if (snifferScript == null) snifferScript = asset("sniffer.js");
        if (snifferScript == null) return;
        Set<String> all = Collections.singleton("*");
        WebViewCompat.addWebMessageListener(w, "sparkySniff", all, (view, message, origin, mainFrame, reply) -> {
            String data = message.getData();
            if (data == null || data.length() > 5000) return;
            try {
                JSONObject o = new JSONObject(data);
                String url = o.optString("u"), type = o.optString("t");
                if (!isWeb(url)) return;
                if (!type.matches("M3U8|MPD|VIDEO|AUDIO")) type = MediaDetect.typeFromUrl(url);
                if (type == null) return;
                boolean verified = o.optBoolean("v");
                // İçerik türü veya içerikle bulunan YouTube adresleri alınmaz.
                if (MediaDetect.typeFromUrl(url) == null && MediaDetect.excluded(url)) return;
                String referer = isWeb(origin.toString()) ? origin.toString() + "/" : null;
                Media found = new Media(url, type, referer, view.getSettings().getUserAgentString())
                    .from(MediaDetect.PAGE | (verified ? MediaDetect.VERIFIED : 0));
                addMedia(t, found);
                // Oynatıcının kullandığı uzantısız adres aslında HLS olabilir.
                if (type.equals("VIDEO") && MediaDetect.typeFromUrl(url) == null) verify(t, found);
            } catch (org.json.JSONException ignored) {}
        });
        WebViewCompat.addDocumentStartJavaScript(w, snifferScript, all);
    }
    /** Service worker istekleri WebViewClient'a gelmez; ayrı dinlenir. */
    private void hookServiceWorker() { hookServiceWorker(false); }
    private void hookServiceWorker(boolean incognito) {
        android.webkit.ServiceWorkerController c = multiProfile
            ? ProfileStore.getInstance().getOrCreateProfile(profileName(incognito)).getServiceWorkerController()
            : android.webkit.ServiceWorkerController.getInstance();
        c.setServiceWorkerClient(new android.webkit.ServiceWorkerClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest r) {
                String url = r.getUrl().toString(), method = r.getMethod();
                Map<String, String> headers = r.getRequestHeaders();
                runOnUiThread(() -> {
                    Tab t = workerTab(header(headers, "Referer"), header(headers, "Origin"), incognito);
                    if (t == null) return;
                    sniff(t, url, headers, MediaDetect.WORKER);
                    if (method.equals("GET") && MediaDetect.worthChecking(url, header(headers, "Accept")))
                        verify(t, new Media(url, "LINK", header(headers, "Referer"), header(headers, "User-Agent")).from(MediaDetect.WORKER));
                });
                return null;
            }
        });
    }
    /**
     * Android isteğin hangi sekmeden geldiğini bildirmez. Önce aynı siteyi açan sekme,
     * yoksa ekrandaki sekme seçilir. Profil ayrımı yoksa gizli sekmeye yazılmaz.
     */
    private Tab workerTab(String referer, String origin, boolean incognito) {
        String from = referer != null ? hostOf(referer) : origin != null ? hostOf(origin) : "";
        Tab shown = current < tabs.size() && tabs.get(current).incognito == incognito ? tabs.get(current) : null;
        if (!from.isEmpty()) {
            if (shown != null && sameSite(from, hostOf(shown.url))) return shown;
            for (Tab t : tabs) if (t.incognito == incognito && t.web != null && sameSite(from, hostOf(t.url))) return t;
        }
        return shown;
    }
    private boolean isShown(Tab t) { return current < tabs.size() && tabs.get(current) == t && t.web != null && t.web.getParent() != null; }
    private void applySettings(WebView w) {
        WebSettings s = w.getSettings();
        s.setLoadsImagesAutomatically(!store.flag("noimg", false));
        s.setTextZoom(Integer.parseInt(store.text("zoom", "100")));
        s.setMediaPlaybackRequiresUserGesture(true);
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) WebViewCompat.setAudioMuted(w, store.flag("mute", false));
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING))
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(s, th.dark && store.flag("forcedark", false));
    }
    void applySettings() { for (Tab t : tabs) if (t.web != null) { applySettings(t.web); siteRules(t, t.web, t.url); } }
    void applyAgent(WebView w, boolean desktop) {
        w.getSettings().setUserAgentString(desktop ? "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36" : null);
    }
    private void exitFull() {
        if (fullView == null) return;
        fullHolder.removeAllViews(); fullHolder.setVisibility(View.GONE); fullView = null;
        getWindow().getDecorView().setSystemUiVisibility(oldFlags);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        fullCallback.onCustomViewHidden();
    }
    private void openExternal(String u, String from) {
        String rule = sitePref("open", from);
        if (rule.equals("block") || !rule.equals("ask") && !store.flag("external", true)) return;
        try {
            Intent i = u.startsWith("intent:") ? Intent.parseUri(u, Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, Uri.parse(u));
            String scheme = i.getScheme();
            if ("file".equals(scheme) || "content".equals(scheme) || "sparky".equals(scheme)) return;
            i.addCategory(Intent.CATEGORY_BROWSABLE); i.setComponent(null); i.setSelector(null);
            ask().setMessage("Bu bağlantı başka bir uygulamada açılsın mı?").setPositiveButton("Aç", (d, w) -> {
                try { startActivity(i); } catch (ActivityNotFoundException | SecurityException e) { toast("Uygun uygulama yok"); }
            }).setNegativeButton("Vazgeç", null).show();
        } catch (java.net.URISyntaxException e) { toast("Bağlantı açılamadı"); }
    }
    private void voice() {
        try {
            picking = true;
            startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM), REQ_VOICE);
        } catch (ActivityNotFoundException e) { picking = false; toast("Bu telefonda sesli arama uygulaması yok"); }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCallback = null;
        } else if (req == REQ_VOICE) {
            picking = false;
            ArrayList<String> r = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (res == RESULT_OK && r != null && !r.isEmpty()) go(r.get(0));
        }
    }

    // ---------- Gezinme ----------
    static final String[] ENGINES = {"Google", "Bing", "Yahoo", "Yandex", "Qwant", "DuckDuckGo", "Brave Search", "Startpage", "Ecosia"};
    static final String[] ENGINE_URLS = {"https://www.google.com/search?q=", "https://www.bing.com/search?q=", "https://search.yahoo.com/search?p=",
        "https://yandex.com.tr/search/?text=", "https://www.qwant.com/?q=", "https://duckduckgo.com/?q=", "https://search.brave.com/search?q=",
        "https://www.startpage.com/sp/search?query=", "https://www.ecosia.org/search?q="};
    String engineName() { return ENGINES[Math.max(0, Arrays.asList(ENGINE_URLS).indexOf(store.text("engine", ENGINE_URLS[0])))]; }
    private void go(String input) {
        String s = input.trim();
        if (s.isEmpty()) return;
        String url;
        if (isWeb(s)) url = s;
        else if (!s.contains(" ") && Patterns.WEB_URL.matcher(s).matches()) url = "https://" + s;
        else url = store.text("engine", ENGINE_URLS[0]) + Uri.encode(s);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(address.getWindowToken(), 0);
        address.clearFocus();
        open(url);
    }
    void open(String url) {
        Tab t = tab();
        if (t.offline != null && t.web != null) { detach(t.web); t.web.destroy(); t.web = null; t.offline = null; }
        t.url = url;
        if (t.web == null) t.web = createWeb(t);
        siteRules(t, t.web, url);
        show(t.web); t.web.onResume(); t.web.loadUrl(url); refreshBar();
    }
    void openOffline(String path, String url, String title) {
        capture();
        Tab t = new Tab(); t.offline = path; t.url = url; t.title = title;
        tabs.add(t); select(tabs.size() - 1);
    }
    void reload() { if (onPage()) tab().web.reload(); }
    boolean canForward() { return tab().web != null && tab().web.canGoForward(); }
    void forward() {
        Tab t = tab();
        if (!onPage() && !t.url.isEmpty()) select(current);
        else if (canForward()) t.web.goForward();
    }
    @Override public void onBackPressed() {
        if (fullView != null) { exitFull(); return; }
        if (address.hasFocus()) { address.clearFocus(); return; }
        if (onPage()) { if (tab().web.canGoBack()) tab().web.goBack(); else showHome(); }
        else if (tabs.size() > 1) closeTab(current);
        else moveTaskToBack(true);
    }

    // ---------- Ana ekran ----------
    JSONArray dial() {
        if (!store.has("dialset_" + myId)) {
            JSONArray a = new JSONArray();
            String[][] d = {{"YouTube", "https://m.youtube.com"}, {"ChatGPT", "https://chatgpt.com"}, {"Haberler", "https://news.google.com"},
                {"Google", "https://www.google.com"}, {"Vikipedi", "https://tr.m.wikipedia.org"}};
            for (String[] x : d) a.put(Store.obj("title", x[0], "url", x[1]));
            store.save("dial_" + myId, a);
            store.setFlag("dialset_" + myId, true);
        }
        return store.list("dial_" + myId);
    }
    private static int siteColor(String name) {
        int[] c = {0xFFE62117, 0xFF10A37F, 0xFF4285F4, 0xFFF97316, 0xFF7C3AED, 0xFF0891B2, 0xFFDB2777};
        if (name.equals("YouTube")) return c[0];
        if (name.equals("ChatGPT")) return c[1];
        return c[(name.hashCode() & 0x7fffffff) % c.length];
    }
    void showHome() {
        Tab t = tab();
        if (t.web != null) t.web.onPause();
        ScrollView sv = new ScrollView(this);
        LinearLayout box = column(); box.setPadding(dp(8), dp(20), dp(8), dp(16));
        LinearLayout head = line(); head.setPadding(dp(8), 0, 0, dp(8));
        head.addView(label(t.incognito ? "Gizli sekme" : "Hızlı arama", 20, th.text), lp(0, -2, 1));
        head.addView(iconButton(R.drawable.i_menu, "Hızlı arama düzenle", v -> showDialMenu()), lp(dp(44), dp(44), 0));
        box.addView(head);
        GridLayout grid = new GridLayout(this); grid.setColumnCount(5);
        int cell = (getResources().getDisplayMetrics().widthPixels - dp(16)) / 5;
        JSONArray a = dial();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i); final int n = i;
            String name = o.optString("title");
            LinearLayout c = column(); c.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView ic = bold(name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(new Locale("tr")), 22);
            ic.setTextColor(siteColor(name)); ic.setGravity(Gravity.CENTER); ic.setBackground(round(th.card, dp(20)));
            c.addView(ic, lp(cell - dp(14), cell - dp(14), 0));
            TextView nm = oneLine(name, 12, th.text); nm.setGravity(Gravity.CENTER); nm.setPadding(dp(2), dp(7), dp(2), dp(14));
            c.addView(nm, lp(-1, -2, 0));
            c.setOnClickListener(v -> open(o.optString("url")));
            c.setOnLongClickListener(v -> {
                ask().setMessage("\"" + name + "\" kaldırılsın mı?").setPositiveButton("Kaldır", (d, w) -> {
                    JSONArray cur = dial(); cur.remove(n); store.save("dial_" + myId, cur); showHome();
                }).setNegativeButton("Vazgeç", null).show();
                return true;
            });
            grid.addView(c, new ViewGroup.LayoutParams(cell, -2));
        }
        box.addView(grid);
        if (t.incognito) {
            TextView n = label("Bu sekmenin geçmişi kaydedilmez. İndirilen dosyalar kalır. Siteler ve internet sağlayıcın seni yine görebilir.", 13, th.dim);
            n.setPadding(dp(8), dp(12), dp(8), 0); box.addView(n);
        }
        if (!multiProfile) {
            TextView warn = label("⚠ Bu telefonun WebView sürümü profilleri ayıramıyor: tarayıcılar çerez ve oturumları PAYLAŞIR. Android System WebView'i güncelle.", 13, th.text);
            warn.setBackground(round(0x33FFB020, dp(14))); warn.setPadding(dp(14), dp(14), dp(14), dp(14));
            box.addView(warn, margins(-1, -2, 8, 12, 8, 0));
        }
        sv.addView(box);
        show(sv);
        address.clearFocus(); refreshBar(); progress.setVisibility(View.INVISIBLE);
    }

    void addHistory(String url, String title) {
        String key = "hist_" + myId;
        JSONArray a = store.list(key), out = new JSONArray().put(Store.obj("url", url, "title", title == null ? url : title, "time", System.currentTimeMillis()));
        for (int i = 0; i < a.length() && out.length() < 500; i++) if (!url.equals(a.optJSONObject(i).optString("url"))) out.put(a.opt(i));
        store.save(key, out);
    }
    void copy(String s) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("link", s));
        toast("Kopyalandı");
    }
}
