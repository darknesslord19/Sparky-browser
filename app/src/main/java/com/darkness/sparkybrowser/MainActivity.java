package com.darkness.sparkybrowser;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

public class MainActivity extends Activity {
    private static final int BG = 0xFF0F1117, CARD = 0xFF1B1E27, TEXT = 0xFFF2F3F5, DIM = 0xFF8D93A3;
    private static final int REQ_FILE = 1;
    private static final String INCOGNITO = "incognito";

    private static final class Tab {
        WebView web; String url = ""; String title = "Yeni Sekme"; boolean incognito, desktop;
    }

    private Store store;
    private JSONObject me;
    private boolean multiProfile, locked;
    private final List<Tab> tabs = new ArrayList<>();
    private int current = 0;
    private FrameLayout root, content, fullHolder;
    private LinearLayout page;
    private EditText address;
    private ProgressBar progress;
    private TextView badge, tabButton;
    private ValueCallback<Uri[]> fileCallback;
    private View fullView;
    private WebChromeClient.CustomViewCallback fullCallback;
    private Dialog lockDialog;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new Store(this);
        multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
        purgeProfiles();
        me = store.browser(store.activeId());
        if (me == null) { store.setActive("main"); me = store.browser("main"); }
        buildUi();
        restoreTabs();
        handleIntent(getIntent());
        locked = me.has("pass");
    }

    @Override protected void onResume() {
        super.onResume();
        if (locked) showLock();
        if (current < tabs.size() && tabs.get(current).web != null) tabs.get(current).web.onResume();
    }
    @Override protected void onPause() {
        saveTabs();
        if (current < tabs.size() && tabs.get(current).web != null) tabs.get(current).web.onPause();
        super.onPause();
    }
    @Override protected void onStop() {
        super.onStop();
        // Parolalı tarayıcı, uygulama arka plana geçince yeniden kilitlenir.
        if (me.has("pass") && fileCallback == null) { locked = true; page.setVisibility(View.INVISIBLE); }
    }
    @Override protected void onDestroy() {
        if (lockDialog != null) lockDialog.dismiss();
        for (Tab t : tabs) if (t.web != null) t.web.destroy();
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIntent(i); }
    private void handleIntent(Intent i) {
        Uri u = i == null ? null : i.getData();
        if (u != null && Intent.ACTION_VIEW.equals(i.getAction()) && isWeb(u.toString())) addTab(u.toString(), false);
    }
    private static boolean isWeb(String u) { return u.startsWith("http://") || u.startsWith("https://"); }

    // ---------- Arayüz ----------
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int accent() { return me.optInt("color", 0xFFFFB020); }
    private static GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(radius); return g;
    }
    private TextView label(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private TextView button(String s, int size, String desc, View.OnClickListener l) {
        TextView t = label(s, size, TEXT); t.setGravity(Gravity.CENTER); t.setContentDescription(desc);
        t.setOnClickListener(l); return t;
    }
    private static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(6), dp(8), dp(6));
        badge = button(me.optString("avatar"), 20, "Tarayıcılarım", v -> showBrowsers());
        badge.setBackground(round(CARD, dp(21)));
        top.addView(badge, lp(dp(42), dp(42), 0));
        address = new EditText(this);
        address.setHint("Ara veya adres yaz");
        address.setHintTextColor(DIM); address.setTextColor(TEXT); address.setTextSize(15);
        address.setSingleLine(true); address.setSelectAllOnFocus(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        address.setBackground(round(CARD, dp(21)));
        address.setPadding(dp(16), 0, dp(16), 0);
        address.setOnEditorActionListener((v, a, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            go(address.getText().toString()); return true;
        });
        LinearLayout.LayoutParams al = lp(0, dp(42), 1); al.setMargins(dp(8), 0, dp(4), 0);
        top.addView(address, al);
        top.addView(button("↻", 22, "Yenile", v -> { WebView w = tab().web; if (w != null) w.reload(); }), lp(dp(40), dp(42), 0));
        page.addView(top);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(accent()));
        page.addView(progress, lp(-1, dp(2), 0));
        content = new FrameLayout(this);
        page.addView(content, lp(-1, 0, 1));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setBackgroundColor(CARD);
        bottom.addView(button("‹", 30, "Geri", v -> goBack()), lp(0, dp(52), 1));
        bottom.addView(button("›", 30, "İleri", v -> { WebView w = tab().web; if (w != null && w.canGoForward()) w.goForward(); }), lp(0, dp(52), 1));
        bottom.addView(button("⌂", 26, "Ana sayfa", v -> showHome()), lp(0, dp(52), 1));
        tabButton = button("1", 15, "Sekmeler", v -> showTabs());
        FrameLayout tf = new FrameLayout(this);
        GradientDrawable frame = round(Color.TRANSPARENT, dp(7)); frame.setStroke(dp(2), TEXT);
        tabButton.setBackground(frame);
        tf.addView(tabButton, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        tf.setOnClickListener(v -> showTabs());
        bottom.addView(tf, lp(0, dp(52), 1));
        bottom.addView(button("☰", 22, "Menü", v -> showMenu()), lp(0, dp(52), 1));
        page.addView(bottom);

        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        fullHolder = new FrameLayout(this);
        fullHolder.setBackgroundColor(Color.BLACK);
        fullHolder.setVisibility(View.GONE);
        root.addView(fullHolder, new FrameLayout.LayoutParams(-1, -1));
        // Android 15 kenardan kenara ekran: sistem çubukları ve klavye için boşluk.
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
                page.setPadding(i.left, i.top, i.right, i.bottom);
                return in;
            });
            if (Build.VERSION.SDK_INT < 35) getWindow().setDecorFitsSystemWindows(false);
        }
        setContentView(root);
    }

    // ---------- Sekmeler ----------
    private Tab tab() { return tabs.get(current); }
    private void addTab(String url, boolean incognito) {
        if (incognito && !multiProfile) { toast("Telefonundaki WebView gizli sekmeyi ayıramıyor. WebView'i güncelle."); return; }
        Tab t = new Tab(); t.incognito = incognito; t.url = url == null ? "" : url;
        if (incognito) t.title = "Gizli Sekme";
        tabs.add(t); select(tabs.size() - 1);
    }
    private void select(int i) {
        if (current < tabs.size() && tabs.get(current).web != null) tabs.get(current).web.onPause();
        current = Math.max(0, Math.min(i, tabs.size() - 1));
        tabButton.setText(String.valueOf(tabs.size()));
        Tab t = tab();
        if (t.url.isEmpty()) { showHome(); return; }
        if (t.web == null) { t.web = createWeb(t); t.web.loadUrl(t.url); }
        show(t.web); t.web.onResume();
        address.setText(t.url); progress.setVisibility(View.INVISIBLE);
    }
    private void show(View v) {
        content.removeAllViews();
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
    }
    private void closeTab(int i) {
        Tab t = tabs.remove(i);
        content.removeAllViews();
        if (t.web != null) t.web.destroy();
        if (t.incognito) clearIncognitoIfUnused();
        if (i < current) current--;
        if (tabs.isEmpty()) addTab("", false); else select(current);
    }
    private void clearIncognitoIfUnused() {
        for (Tab t : tabs) if (t.incognito) return;
        if (multiProfile) wipe(ProfileStore.getInstance().getOrCreateProfile(INCOGNITO));
    }
    private void saveTabs() {
        JSONArray a = new JSONArray(); int active = 0;
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            if (t.incognito) continue;
            if (i == current) active = a.length();
            a.put(Store.obj("url", t.url, "title", t.title, "active", false));
        }
        if (a.length() > 0) Store.set(a.optJSONObject(active), "active", true);
        store.save("tabs_" + me.optString("id"), a);
    }
    private void restoreTabs() {
        if (multiProfile) wipe(ProfileStore.getInstance().getOrCreateProfile(INCOGNITO));
        JSONArray a = store.list("tabs_" + me.optString("id")); int active = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            Tab t = new Tab(); t.url = o.optString("url"); t.title = o.optString("title"); tabs.add(t);
            if (o.optBoolean("active")) active = i;
        }
        if (tabs.isEmpty()) tabs.add(new Tab());
        select(active);
    }

    // ---------- WebView ----------
    private String profileName(boolean incognito) {
        if (incognito) return INCOGNITO;
        String id = me.optString("id");
        return id.equals("main") ? Profile.DEFAULT_PROFILE_NAME : id;
    }
    private CookieManager cookies(boolean incognito) {
        return multiProfile ? ProfileStore.getInstance().getOrCreateProfile(profileName(incognito)).getCookieManager() : CookieManager.getInstance();
    }
    private WebView createWeb(Tab t) {
        WebView w = new WebView(this);
        // Profil, WebView başka bir işte kullanılmadan önce atanmalı.
        if (multiProfile) WebViewCompat.setProfile(w, profileName(t.incognito));
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setLoadsImagesAutomatically(!store.flag("noimg", false));
        s.setTextZoom(Integer.parseInt(store.text("zoom", "100")));
        applyAgent(w, t.desktop);
        cookies(t.incognito).setAcceptThirdPartyCookies(w, false);
        final String[] pageHost = {""};
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (isWeb(u)) return false;
                if (r.hasGesture() && r.isForMainFrame()) openExternal(u);
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String h = r.getUrl().getHost();
                if (!r.isForMainFrame() && store.flag("adblock", true) && AdBlock.blocked(h))
                    return new WebResourceResponse("text/plain", "utf-8", new java.io.ByteArrayInputStream(new byte[0]));
                return null;
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap f) {
                t.url = url;
                if (isShown(t) && !address.hasFocus()) address.setText(url);
            }
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
                if (!isWeb(url)) return;
                t.url = url;
                if (isShown(t) && !address.hasFocus()) address.setText(url);
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (!t.incognito && isWeb(url)) addHistory(url, v.getTitle());
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                if (t.web == v) { content.removeView(v); t.web = null; v.destroy(); showHome(false); toast("Sayfa çöktü, sekmeyi yeniden aç."); }
                return true;
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) {
                if (!isShown(t)) return;
                progress.setProgress(p); progress.setVisibility(p < 100 ? View.VISIBLE : View.INVISIBLE);
            }
            @Override public void onReceivedTitle(WebView v, String title) { t.title = title; }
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
                getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }
            @Override public void onHideCustomView() { exitFull(); }
        });
        w.setDownloadListener((url, agent, disposition, mime, len) -> askDownload(t, url, agent, disposition, mime));
        w.setOnLongClickListener(v -> {
            WebView.HitTestResult h = w.getHitTestResult();
            String link = h.getExtra();
            if (link == null || !isWeb(link)) return false;
            new AlertDialog.Builder(this).setTitle(link).setItems(new String[]{"Yeni sekmede aç", "Gizli sekmede aç", "Bağlantıyı kopyala"}, (d, i) -> {
                if (i == 2) copy(link); else addTab(link, i == 1 || t.incognito);
            }).show();
            return true;
        });
        return w;
    }
    private boolean isShown(Tab t) { return current < tabs.size() && tabs.get(current) == t && t.web != null && t.web.getParent() != null; }
    private void applyAgent(WebView w, boolean desktop) {
        w.getSettings().setUserAgentString(desktop ? "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36" : null);
    }
    private void exitFull() {
        if (fullView == null) return;
        fullHolder.removeAllViews(); fullHolder.setVisibility(View.GONE); fullView = null;
        getWindow().getDecorView().setSystemUiVisibility(0);
        fullCallback.onCustomViewHidden();
    }
    private void openExternal(String u) {
        try {
            Intent i = u.startsWith("intent:") ? Intent.parseUri(u, Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, Uri.parse(u));
            String scheme = i.getScheme();
            if ("file".equals(scheme) || "content".equals(scheme)) return;
            i.addCategory(Intent.CATEGORY_BROWSABLE); i.setComponent(null); i.setSelector(null);
            new AlertDialog.Builder(this).setMessage("Bu bağlantı başka bir uygulamada açılsın mı?")
                .setPositiveButton("Aç", (d, w) -> {
                    try { startActivity(i); } catch (ActivityNotFoundException | SecurityException e) { toast("Uygun uygulama yok"); }
                }).setNegativeButton("Vazgeç", null).show();
        } catch (java.net.URISyntaxException e) { toast("Bağlantı açılamadı"); }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCallback = null;
        }
    }

    // ---------- Gezinme ----------
    private void go(String input) {
        String s = input.trim();
        if (s.isEmpty()) return;
        String url;
        if (isWeb(s)) url = s;
        else if (!s.contains(" ") && Patterns.WEB_URL.matcher(s).matches()) url = "https://" + s;
        else url = engine() + Uri.encode(s);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(address.getWindowToken(), 0);
        address.clearFocus();
        open(url);
    }
    private String engine() { return store.text("engine", "https://www.google.com/search?q="); }
    private void open(String url) {
        Tab t = tab(); t.url = url;
        if (t.web == null) t.web = createWeb(t);
        show(t.web); t.web.onResume(); address.setText(url); t.web.loadUrl(url);
    }
    private void goBack() {
        Tab t = tab();
        if (t.web != null && t.web.getParent() == null && !t.url.isEmpty()) { select(current); return; }
        if (t.web != null && t.web.getParent() != null && t.web.canGoBack()) t.web.goBack();
        else if (t.web != null && t.web.getParent() != null) showHome();
    }
    @Override public void onBackPressed() {
        if (fullView != null) { exitFull(); return; }
        Tab t = tab();
        if (t.web != null && t.web.getParent() != null) goBack();
        else if (!t.url.isEmpty() && t.web != null) select(current);
        else if (tabs.size() > 1) closeTab(current);
        else super.onBackPressed();
    }

    // ---------- Ana sayfa ----------
    private void showHome() { showHome(true); }
    private void showHome(boolean pause) {
        Tab t = tab();
        if (pause && t.web != null) t.web.onPause();
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(16), dp(36), dp(16), dp(16));
        TextView logo = label(me.optString("avatar"), 54, accent()); logo.setGravity(Gravity.CENTER);
        box.addView(logo);
        TextView name = label(t.incognito ? "Gizli Sekme" : me.optString("name"), 22, TEXT); name.setGravity(Gravity.CENTER);
        box.addView(name);
        TextView sub = label(t.incognito ? "Bu sekmelerin geçmişi kaydedilmez. Siteler ve internet sağlayıcın seni yine görebilir." : "Tek uygulama, birden çok tarayıcı", 13, DIM);
        sub.setGravity(Gravity.CENTER); sub.setPadding(0, dp(4), 0, dp(28));
        box.addView(sub);
        String[][] dial = {{"G", "Google", "https://www.google.com"}, {"▶", "YouTube", "https://m.youtube.com"},
            {"W", "Vikipedi", "https://tr.m.wikipedia.org"}, {"⌘", "GitHub", "https://github.com"},
            {"✉", "Gmail", "https://mail.google.com"}, {"X", "X", "https://x.com"},
            {"r/", "Reddit", "https://www.reddit.com"}, {"✈", "Telegram", "https://web.telegram.org"}};
        GridLayout grid = new GridLayout(this); grid.setColumnCount(4);
        int cell = (getResources().getDisplayMetrics().widthPixels - dp(32)) / 4;
        for (String[] d : dial) {
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView ic = label(d[0], 20, accent()); ic.setGravity(Gravity.CENTER); ic.setBackground(round(CARD, dp(18)));
            c.addView(ic, lp(dp(56), dp(56), 0));
            TextView n = label(d[1], 12, DIM); n.setGravity(Gravity.CENTER); n.setPadding(0, dp(6), 0, dp(14));
            c.addView(n);
            c.setOnClickListener(v -> open(d[2]));
            grid.addView(c, new ViewGroup.LayoutParams(cell, -2));
        }
        box.addView(grid, lp(-2, -2, 0));
        if (!multiProfile) {
            TextView warn = label("⚠ Bu telefonun WebView sürümü profilleri ayıramıyor: tarayıcılar çerez ve oturumları PAYLAŞIR. Android System WebView'i güncelle.", 13, 0xFFFFC46B);
            warn.setBackground(round(CARD, dp(12))); warn.setPadding(dp(12), dp(12), dp(12), dp(12));
            box.addView(warn);
        }
        sv.addView(box);
        show(sv);
        address.setText(""); address.clearFocus(); progress.setVisibility(View.INVISIBLE);
    }

    // ---------- Alt paneller ----------
    private Dialog sheet(String title, View body) {
        Dialog d = new Dialog(this, android.R.style.Theme_Material_Dialog_NoActionBar);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(12)); box.setBackground(round(BG, dp(22)));
        TextView h = label(title, 19, TEXT); h.setPadding(0, 0, 0, dp(12));
        box.addView(h);
        ScrollView sv = new ScrollView(this); sv.addView(body);
        box.addView(sv, lp(-1, -2, 0));
        d.setContentView(box);
        Window w = d.getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        w.setLayout(-1, -2); w.setGravity(Gravity.BOTTOM);
        d.show();
        return d;
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row(String icon, String title, String sub, View.OnClickListener click, String action, View.OnClickListener onAction) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(round(CARD, dp(14))); r.setPadding(dp(12), dp(10), dp(6), dp(10));
        TextView ic = label(icon, 20, accent()); ic.setGravity(Gravity.CENTER);
        r.addView(ic, lp(dp(36), -2, 0));
        LinearLayout mid = column(); mid.setPadding(dp(10), 0, 0, 0);
        TextView a = label(title, 15, TEXT); a.setSingleLine(true); a.setEllipsize(TextUtils.TruncateAt.END); mid.addView(a);
        if (sub != null) { TextView b = label(sub, 12, DIM); b.setSingleLine(true); b.setEllipsize(TextUtils.TruncateAt.END); mid.addView(b); }
        r.addView(mid, lp(0, -2, 1));
        if (action != null) r.addView(button(action, 18, action.equals("✕") ? "Kaldır" : "Seçenekler", onAction), lp(dp(44), dp(40), 0));
        r.setOnClickListener(click);
        LinearLayout.LayoutParams p = lp(-1, -2, 0); p.setMargins(0, 0, 0, dp(8)); r.setLayoutParams(p);
        return r;
    }

    private void showTabs() {
        LinearLayout l = column(); final Dialog[] d = new Dialog[1];
        for (int i = 0; i < tabs.size(); i++) {
            final int n = i; Tab t = tabs.get(i);
            l.addView(row(t.incognito ? "🕶" : (i == current ? "●" : "○"), t.url.isEmpty() ? (t.incognito ? "Gizli Sekme" : "Yeni Sekme") : t.title,
                t.url.isEmpty() ? null : t.url, v -> { d[0].dismiss(); select(n); },
                "✕", v -> { d[0].dismiss(); closeTab(n); showTabs(); }));
        }
        l.addView(row("＋", "Yeni sekme", null, v -> { d[0].dismiss(); addTab("", false); }, null, null));
        l.addView(row("🕶", "Yeni gizli sekme", null, v -> { d[0].dismiss(); addTab("", true); }, null, null));
        d[0] = sheet(tabs.size() + " sekme", l);
    }

    private void showMenu() {
        GridLayout g = new GridLayout(this); g.setColumnCount(4);
        final Dialog[] d = new Dialog[1];
        int cell = (getResources().getDisplayMetrics().widthPixels - dp(48)) / 4;
        Tab t = tab();
        boolean onPage = t.web != null && t.web.getParent() != null;
        String[][] items = {{"⚡", "Tarayıcılar"}, {"★", "Yer imleri"}, {"🕘", "Geçmiş"}, {"⬇", "İndirilenler"},
            {"☆", "Yer imi ekle"}, {"🕶", "Gizli sekme"}, {"🖥", t.desktop ? "Mobil site" : "Masaüstü"}, {"🔎", "Sayfada bul"},
            {"🛡", store.flag("adblock", true) ? "Engel: Açık" : "Engel: Kapalı"}, {"↗", "Paylaş"}, {"🧹", "Veri sil"}, {"⚙", "Ayarlar"}};
        for (int i = 0; i < items.length; i++) {
            final int n = i;
            TextView b = button(items[i][0] + "\n" + items[i][1], 12, items[i][1], v -> {
                d[0].dismiss();
                if ((n == 4 || n == 6 || n == 7 || n == 9) && !onPage) { toast("Önce bir sayfa aç"); return; }
                switch (n) {
                    case 0: showBrowsers(); break;
                    case 1: showLinks("bm_", "Yer imleri"); break;
                    case 2: showLinks("hist_", "Geçmiş"); break;
                    case 3: try { startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); } catch (ActivityNotFoundException e) { toast("İndirilenler açılamadı"); } break;
                    case 4: addBookmark(t); break;
                    case 5: addTab("", true); break;
                    case 6: t.desktop = !t.desktop; applyAgent(t.web, t.desktop); t.web.reload(); break;
                    case 7: findInPage(t.web); break;
                    case 8: store.flag("adblock", !store.flag("adblock", true), true); if (onPage) t.web.reload(); break;
                    case 9: startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t.url), "Paylaş")); break;
                    case 10: confirmClear(); break;
                    default: showSettings();
                }
            });
            b.setBackground(round(CARD, dp(14))); b.setLineSpacing(dp(4), 1f);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = cell - dp(8); p.height = dp(74); p.setMargins(dp(4), dp(4), dp(4), dp(4));
            g.addView(b, p);
        }
        d[0] = sheet(me.optString("avatar") + "  " + me.optString("name"), g);
    }

    // ---------- Browser++ ----------
    private void showBrowsers() {
        LinearLayout l = column(); final Dialog[] d = new Dialog[1];
        JSONArray a = store.browsers();
        for (int i = 0; i < a.length(); i++) {
            JSONObject b = a.optJSONObject(i); String id = b.optString("id");
            boolean active = id.equals(me.optString("id"));
            LinearLayout r = row(b.optString("avatar"), b.optString("name") + (b.has("pass") ? "  🔒" : ""), active ? "Şu an bunu kullanıyorsun" : "Geçmek için dokun",
                v -> { d[0].dismiss(); if (!active) guard(b, () -> switchTo(id)); },
                "⋮", v -> { d[0].dismiss(); guard(b, () -> browserOptions(id)); });
            if (active) { GradientDrawable bg = round(CARD, dp(14)); bg.setStroke(dp(2), b.optInt("color")); r.setBackground(bg); }
            l.addView(r);
        }
        l.addView(row("＋", "Yeni tarayıcı oluştur", null, v -> { d[0].dismiss(); editBrowser(null); }, null, null));
        d[0] = sheet("Tarayıcıların", l);
    }
    private void switchTo(String id) {
        saveTabs();
        for (Tab t : tabs) if (t.incognito && multiProfile) { wipe(ProfileStore.getInstance().getOrCreateProfile(INCOGNITO)); break; }
        store.setActive(id);
        // Parola az önce doğrulandı; yeni ekranda tekrar sorma.
        getIntent().setData(null).putExtra("unlocked", id);
        recreate();
    }
    private void browserOptions(String id) {
        JSONObject b = store.browser(id);
        List<String> items = new ArrayList<>(Arrays.asList("Ad, simge ve renk", b.has("pass") ? "Parolayı değiştir" : "Parola koy"));
        if (b.has("pass")) items.add("Parolayı kaldır");
        if (!id.equals("main") && !id.equals(me.optString("id"))) items.add("Tarayıcıyı sil");
        new AlertDialog.Builder(this).setTitle(b.optString("name")).setItems(items.toArray(new String[0]), (d, i) -> {
            String s = items.get(i);
            if (i == 0) editBrowser(b);
            else if (s.equals("Parolayı kaldır")) { b.remove("pass"); b.remove("salt"); b.remove("hint"); store.putBrowser(b); refreshMe(); toast("Parola kaldırıldı"); }
            else if (s.equals("Tarayıcıyı sil")) new AlertDialog.Builder(this).setMessage("\"" + b.optString("name") + "\" ve verileri silinsin mi? İndirilen dosyalar kalır.")
                .setPositiveButton("Sil", (x, y) -> deleteBrowser(id)).setNegativeButton("Vazgeç", null).show();
            else askNewPass(b);
        }).show();
    }
    private void deleteBrowser(String id) {
        if (multiProfile) {
            JSONArray q = store.list("purge"); q.put(id); store.save("purge", q);
        }
        store.removeBrowser(id);
        purgeProfiles();
        toast("Tarayıcı silindi");
    }
    /** Bellekte yüklü profil hemen silinemez; o durumda sonraki açılışta yeniden denenir. */
    private void purgeProfiles() {
        if (!multiProfile) return;
        JSONArray q = store.list("purge"), left = new JSONArray();
        for (int i = 0; i < q.length(); i++) {
            try { ProfileStore.getInstance().deleteProfile(q.optString(i)); }
            catch (IllegalStateException e) { left.put(q.optString(i)); }
        }
        store.save("purge", left);
    }
    private void refreshMe() { me = store.browser(me.optString("id")); badge.setText(me.optString("avatar")); }
    private EditText field(String hint, String value, int type) {
        EditText e = new EditText(this); e.setHint(hint); e.setText(value); e.setInputType(type); return e;
    }
    private LinearLayout form(View... views) {
        LinearLayout l = column(); l.setPadding(dp(20), dp(8), dp(20), 0);
        for (View v : views) l.addView(v);
        return l;
    }
    private void editBrowser(JSONObject existing) {
        EditText name = field("Tarayıcı adı", existing == null ? "" : existing.optString("name"), InputType.TYPE_CLASS_TEXT);
        String[] avatars = {"⚡", "🦊", "🐱", "🐼", "🚀", "💼", "🎮", "🎬", "🛒", "📚", "🔥", "🌙"};
        int[] colors = {0xFFFFB020, 0xFF4F8CFF, 0xFF34D399, 0xFFF472B6, 0xFFA78BFA, 0xFFF87171, 0xFF22D3EE};
        String[] colorNames = {"Sarı", "Mavi", "Yeşil", "Pembe", "Mor", "Kırmızı", "Turkuaz"};
        Spinner av = new Spinner(this), co = new Spinner(this);
        av.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, avatars));
        co.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, colorNames));
        if (existing != null) {
            av.setSelection(Math.max(0, Arrays.asList(avatars).indexOf(existing.optString("avatar"))));
            for (int i = 0; i < colors.length; i++) if (colors[i] == existing.optInt("color")) co.setSelection(i);
        }
        new AlertDialog.Builder(this).setTitle(existing == null ? "Yeni tarayıcı" : "Tarayıcıyı düzenle")
            .setView(form(name, label("Simge", 12, DIM), av, label("Tema rengi", 12, DIM), co))
            .setPositiveButton("Kaydet", (d, w) -> {
                String n = name.getText().toString().trim();
                if (n.isEmpty()) { toast("Geçerli bir ad yaz"); return; }
                JSONObject b = existing != null ? existing : Store.newBrowser(Store.newId(), n, "", 0);
                Store.set(b, "name", n); Store.set(b, "avatar", avatars[av.getSelectedItemPosition()]); Store.set(b, "color", colors[co.getSelectedItemPosition()]);
                store.putBrowser(b);
                if (b.optString("id").equals(me.optString("id"))) { refreshMe(); saveTabs(); getIntent().setData(null).putExtra("unlocked", me.optString("id")); recreate(); }
                else showBrowsers();
            }).setNegativeButton("Vazgeç", null).show();
    }
    private static final int SECRET = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    private void askNewPass(JSONObject b) {
        EditText a = field("Yeni parola (en az 4 karakter)", "", SECRET), c = field("Parolayı tekrar yaz", "", SECRET);
        EditText hint = field("İpucu (isteğe bağlı)", "", InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle("Parola").setView(form(a, c, hint)).setPositiveButton("Kaydet", (d, w) -> {
            String p = a.getText().toString();
            if (p.length() < 4 || !p.equals(c.getText().toString())) { toast("Parolalar kısa veya aynı değil"); return; }
            Store.setPass(b, p, hint.getText().toString().trim()); store.putBrowser(b); refreshMe(); toast("Parola kaydedildi");
        }).setNegativeButton("Vazgeç", null).show();
    }
    private void guard(JSONObject b, Runnable ok) {
        if (!b.has("pass")) { ok.run(); return; }
        EditText e = field("Parola", "", SECRET);
        String hint = b.optString("hint");
        new AlertDialog.Builder(this).setTitle("🔒 " + b.optString("name")).setMessage(hint.isEmpty() ? null : "İpucu: " + hint).setView(form(e))
            .setPositiveButton("Aç", (d, w) -> { if (Store.checkPass(b, e.getText().toString())) ok.run(); else toast("Yanlış parola"); })
            .setNegativeButton("Vazgeç", null).show();
    }
    private void showLock() {
        if (me.optString("id").equals(getIntent().getStringExtra("unlocked"))) { getIntent().removeExtra("unlocked"); unlock(); return; }
        if (lockDialog != null && lockDialog.isShowing()) return;
        page.setVisibility(View.INVISIBLE);
        Dialog d = new Dialog(this, android.R.style.Theme_Material_NoActionBar);
        EditText e = field("Parola", "", SECRET);
        String hint = me.optString("hint");
        TextView title = label("🔒 " + me.optString("name") + (hint.isEmpty() ? "" : "\nİpucu: " + hint), 18, TEXT);
        Button ok = new Button(this); ok.setText("Kilidi aç");
        ok.setOnClickListener(v -> { if (Store.checkPass(me, e.getText().toString())) { d.dismiss(); unlock(); } else toast("Yanlış parola"); });
        Button other = new Button(this); other.setText("Başka tarayıcıya geç");
        other.setOnClickListener(v -> showBrowsers());
        LinearLayout f = form(title, e, ok, other); f.setGravity(Gravity.CENTER_VERTICAL); f.setBackgroundColor(BG);
        d.setContentView(f);
        d.setCancelable(false);
        d.setOnKeyListener((x, key, ev) -> { if (key == KeyEvent.KEYCODE_BACK) { moveTaskToBack(true); return true; } return false; });
        lockDialog = d; d.show();
    }
    private void unlock() { locked = false; page.setVisibility(View.VISIBLE); }

    // ---------- Yer imleri / geçmiş ----------
    private void addHistory(String url, String title) {
        String key = "hist_" + me.optString("id");
        JSONArray a = store.list(key), out = new JSONArray().put(Store.obj("url", url, "title", title == null ? url : title, "time", System.currentTimeMillis()));
        for (int i = 0; i < a.length() && out.length() < 500; i++) if (!url.equals(a.optJSONObject(i).optString("url"))) out.put(a.opt(i));
        store.save(key, out);
    }
    private void addBookmark(Tab t) {
        String key = "bm_" + me.optString("id");
        JSONArray a = store.list(key);
        for (int i = 0; i < a.length(); i++) if (t.url.equals(a.optJSONObject(i).optString("url"))) { toast("Zaten yer imlerinde"); return; }
        a.put(Store.obj("url", t.url, "title", t.title));
        store.save(key, a); toast("Yer imine eklendi");
    }
    private void showLinks(String prefix, String heading) {
        String key = prefix + me.optString("id");
        JSONArray a = store.list(key);
        LinearLayout l = column(); final Dialog[] d = new Dialog[1];
        for (int i = 0; i < Math.min(a.length(), 200); i++) {
            JSONObject o = a.optJSONObject(i); final int n = i;
            l.addView(row(prefix.equals("bm_") ? "★" : "🕘", o.optString("title"), o.optString("url"), v -> { d[0].dismiss(); open(o.optString("url")); },
                "✕", v -> { a.remove(n); store.save(key, a); d[0].dismiss(); showLinks(prefix, heading); }));
        }
        if (a.length() == 0) l.addView(label("Henüz bir şey yok.", 14, DIM));
        d[0] = sheet(heading, l);
    }

    // ---------- Veri silme / ayarlar ----------
    private static void wipe(Profile p) {
        p.getCookieManager().removeAllCookies(null); p.getWebStorage().deleteAllData(); p.getGeolocationPermissions().clearAll();
    }
    private void confirmClear() {
        String warn = multiProfile ? "Yalnızca bu tarayıcının" : "WebView profilleri ayıramadığı için TÜM tarayıcıların";
        new AlertDialog.Builder(this).setTitle("Veri sil").setMessage(warn + " çerezleri ve site verileri, ayrıca önbellek ile bu tarayıcının geçmişi silinecek.")
            .setPositiveButton("Sil", (d, w) -> {
                if (multiProfile) wipe(ProfileStore.getInstance().getOrCreateProfile(profileName(false)));
                else { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData(); }
                WebView temp = null;
                for (Tab t : tabs) if (t.web != null && !t.incognito) { temp = t.web; break; }
                boolean created = temp == null;
                if (created) { temp = new WebView(this); if (multiProfile) WebViewCompat.setProfile(temp, profileName(false)); }
                temp.clearCache(true);
                if (created) temp.destroy();
                for (Tab t : tabs) if (t.web != null && !t.incognito) t.web.clearHistory();
                store.save("hist_" + me.optString("id"), new JSONArray());
                toast("Veriler silindi");
            }).setNegativeButton("Vazgeç", null).show();
    }
    private void showSettings() {
        String[] engines = {"Google", "DuckDuckGo", "Bing", "Yandex"};
        String[] urls = {"https://www.google.com/search?q=", "https://duckduckgo.com/?q=", "https://www.bing.com/search?q=", "https://yandex.com.tr/search/?text="};
        Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, engines));
        sp.setSelection(Math.max(0, Arrays.asList(urls).indexOf(engine())));
        String[] zooms = {"80", "100", "120", "140"};
        Spinner zm = new Spinner(this);
        zm.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, zooms));
        zm.setSelection(Math.max(0, Arrays.asList(zooms).indexOf(store.text("zoom", "100"))));
        CheckBox img = new CheckBox(this); img.setText("Resimleri yükleme"); img.setChecked(store.flag("noimg", false));
        new AlertDialog.Builder(this).setTitle("Ayarlar").setView(form(label("Arama motoru", 12, DIM), sp, label("Yazı boyutu (%)", 12, DIM), zm, img))
            .setPositiveButton("Kaydet", (d, w) -> {
                store.text("engine", urls[sp.getSelectedItemPosition()], true);
                store.text("zoom", zooms[zm.getSelectedItemPosition()], true);
                store.flag("noimg", img.isChecked(), true);
                for (Tab t : tabs) if (t.web != null) {
                    t.web.getSettings().setTextZoom(Integer.parseInt(store.text("zoom", "100")));
                    t.web.getSettings().setLoadsImagesAutomatically(!img.isChecked());
                }
            }).setNegativeButton("Vazgeç", null).show();
    }

    // ---------- Diğer ----------
    private void findInPage(WebView w) {
        EditText e = field("Aranacak yazı", "", InputType.TYPE_CLASS_TEXT);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Sayfada bul").setView(form(e))
            .setPositiveButton("Sonraki", null).setNegativeButton("Kapat", null).create();
        d.setOnDismissListener(x -> w.clearMatches());
        d.show();
        final String[] last = {""};
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String q = e.getText().toString();
            if (q.equals(last[0])) w.findNext(true); else { last[0] = q; w.findAllAsync(q); }
        });
        d.getWindow().setGravity(Gravity.TOP);
    }
    private void askDownload(Tab t, String url, String agent, String disposition, String mime) {
        if (!isWeb(url)) { toast("Bu indirme türü henüz desteklenmiyor"); return; }
        String name = URLUtil.guessFileName(url, disposition, mime);
        new AlertDialog.Builder(this).setTitle("İndirilsin mi?").setMessage(name).setPositiveButton("İndir", (d, w) -> {
            if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
                toast("İzin verdikten sonra yeniden indir"); return;
            }
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            String c = cookies(t.incognito).getCookie(url);
            if (c != null) r.addRequestHeader("Cookie", c);
            r.addRequestHeader("User-Agent", agent);
            r.setMimeType(mime); r.setTitle(name);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
            toast("İndirme başladı");
        }).setNegativeButton("Vazgeç", null).show();
    }
    private void copy(String s) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("link", s));
        toast("Kopyalandı");
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
