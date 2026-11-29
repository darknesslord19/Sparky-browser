package com.darkness.sparkybrowser;

import android.Manifest;
import android.app.Dialog;
import android.app.DownloadManager;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.view.*;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.widget.*;
import androidx.webkit.WebViewFeature;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;

/** Paneller: menü, sekmeler, Browser++, ayarlar, tema, veri silme ve listeler. */
public class MainActivity extends BrowserActivity {
    private static final int REQ_IMAGE = 10, REQ_BACKUP = 11;
    private Consumer<String> imagePicked;
    private Dialog lockDialog;
    private LinkList linkList;
    private LinkList links() { return linkList == null ? linkList = new LinkList(this) : linkList; }

    // ---------- Menü ----------
    @Override void showMenu() { showMenu(false); }
    void showMenu(boolean all) {
        LinearLayout body = column();
        LinearLayout head = line(); head.setPadding(dp(20), dp(18), dp(14), dp(16));
        head.addView(avatar(me, 62));
        LinearLayout names = column(); names.setPadding(dp(16), 0, 0, 0);
        names.addView(bold(me.optString("name"), 22));
        names.addView(label("Tek Uygulama • Birden Çok Tarayıcı", 13, th.dim));
        head.addView(names, lp(0, -2, 1));
        head.addView(iconButton(R.drawable.i_down, "Kapat", v -> closeSheets()), lp(dp(46), dp(46), 0));
        head.setOnClickListener(v -> then(this::showBrowsers));
        body.addView(head); body.addView(divider());

        if (onPage()) {
            Tab t = tab();
            List<View> items = new ArrayList<>(Arrays.asList(
                tool(R.drawable.i_bookmark, "Yer imi", true, () -> addBookmark(t)),
                tool(R.drawable.i_grid, "Hızlı arama", true, () -> { addDial(t.title, t.url); toast("Hızlı aramaya eklendi"); }),
                tool(R.drawable.i_heart, "Ana ekrana ekle", true, () -> pinPage(t)),
                tool(R.drawable.i_download, "Sayfayı kaydet", true, () -> savePage(t)),
                tool(R.drawable.i_sniffer, "Sniffer", true, this::showSniffer),
                tool(R.drawable.i_openwith, "Birlikte aç", true, () -> openWith(t.url)),
                tool(R.drawable.i_desktop, "Masaüstü", t.desktop, () -> { t.desktop = !t.desktop; applyAgent(t.web, t.desktop); t.web.reload(); }),
                tool(R.drawable.i_translate, "Çevir", true, () -> translate(t)),
                tool(R.drawable.i_shield, "Reklam engelleyici", store.flag("adblock", true), () -> {
                    store.setFlag("adblock", !store.flag("adblock", true)); toast(store.flag("adblock", true) ? "Engelleme açık" : "Engelleme kapalı"); reload(); })));
            if (all) items.addAll(Arrays.asList(
                tool(R.drawable.i_find, "Metin bul", true, this::findInPage),
                tool(R.drawable.i_permission, "Site ayarları", true, () -> showSitePanel(t)),
                tool(R.drawable.i_print, "Yazdır", true, () -> print(t)),
                tool(R.drawable.i_textsize, "Yazı boyutu", true, this::showTextSize),
                tool(R.drawable.i_prank, "Düzenle ve şaka yap", t.editing, () -> editPage(t)),
                tool(R.drawable.i_share, "Paylaş", true, () -> share(t.url)),
                linkTool()));
            else items.add(tool(R.drawable.i_daha, "Daha", true, () -> showMenu(true)));
            body.addView(tools(items.toArray(new View[0])));
        } else {
            body.addView(tiles(3,
                tile(R.drawable.i_browsers, "Browser++", this::showBrowsers),
                tile(R.drawable.i_incognito, "Gizli sekme", () -> addTab("", true)),
                tile(R.drawable.i_heart, "Varsayılan yap", this::makeDefault)));
        }
        body.addView(divider());
        body.addView(tiles(2,
            wide(R.drawable.i_history, "Geçmiş", () -> showLinks("hist_", "Geçmiş")),
            wide(R.drawable.i_bookmark, "Yer imleri", () -> showLinks("bm_", "Yer imleri")),
            wide(R.drawable.i_download, "İndirilenler", () -> showDownloads("Tüm")),
            wide(R.drawable.i_offline, "Çevrimdışı", this::showOffline)));
        body.addView(divider());
        LinearLayout bar = line(); bar.setPadding(dp(8), dp(8), dp(8), dp(10));
        bar.addView(circle(R.drawable.i_settings, "Ayarlar", () -> showSettings()), lp(0, dp(52), 1));
        bar.addView(circle(R.drawable.i_fire, "Hızlı yakma", () -> showBurn()), lp(0, dp(52), 1));
        bar.addView(circle(R.drawable.i_palette, "Tema", () -> showThemes()), lp(0, dp(52), 1));
        bar.addView(linkCircle(), lp(0, dp(52), 1));
        View fw = circle(R.drawable.i_forward, "İleri", this::forward); fw.setAlpha(canForward() ? 1f : 0.35f);
        bar.addView(fw, lp(0, dp(52), 1));
        bar.addView(circle(R.drawable.i_reload, "Yenile", this::reload), lp(0, dp(52), 1));
        bar.addView(circle(R.drawable.i_power, "Kapat", this::finishAndRemoveTask), lp(0, dp(52), 1));
        body.addView(bar);
        sheet(null, null, body);
    }
    private void then(Runnable r) { closeSheets(); r.run(); }
    /** Alt çubuktaki "Link listem" düğmesi. */
    private View linkCircle() {
        int n = links().count();
        FrameLayout f = (FrameLayout) circle(R.drawable.i_link, n == 0 ? "Link listem" : "Link listem, " + n + " link", () -> links().show());
        if (n > 0) {
            TextView badge = countBadge(n);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, dp(17), Gravity.CENTER);
            // 46 dp'lik dairenin sağ üst köşesi.
            badge.setTranslationX(dp(16)); badge.setTranslationY(-dp(16));
            f.addView(badge, p);
        }
        return f;
    }
    private TextView countBadge(int n) {
        TextView badge = label(String.valueOf(n), 11, Color.WHITE); badge.setGravity(Gravity.CENTER);
        badge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); badge.setBackground(round(Theme.ACCENT, dp(10)));
        badge.setIncludeFontPadding(false); badge.setMinWidth(dp(17)); badge.setPadding(dp(4), 0, dp(4), 0);
        return badge;
    }
    /** Vurgulu "Link listem" düğmesi; köşesinde listedeki link sayısı. */
    private View linkTool() {
        LinearLayout l = (LinearLayout) tool(R.drawable.i_link, "Link listem", true, () -> links().show());
        View image = l.getChildAt(0);
        l.removeViewAt(0);
        image.setBackground(round(th.text, dp(20)));
        ((ImageView) image).setImageTintList(ColorStateList.valueOf(th.bg));
        FrameLayout f = new FrameLayout(this);
        f.addView(image, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER));
        int n = links().count();
        if (n > 0) {
            TextView badge = label(String.valueOf(n), 11, Color.WHITE); badge.setGravity(Gravity.CENTER);
            badge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); badge.setBackground(round(Theme.ACCENT, dp(10)));
            badge.setMinWidth(dp(20)); badge.setPadding(dp(5), 0, dp(5), 0);
            f.addView(badge, new FrameLayout.LayoutParams(-2, dp(20), Gravity.TOP | Gravity.END));
        }
        l.addView(f, 0, lp(dp(62), dp(58), 0));
        return l;
    }
    private ImageView avatar(JSONObject b, int size) {
        ImageView i = new ImageView(this); i.setImageBitmap(Avatar.rounded(this, b, dp(size)));
        i.setLayoutParams(lp(dp(size), dp(size), 0)); return i;
    }
    private View circle(int res, String description, Runnable run) {
        FrameLayout f = new FrameLayout(this);
        ImageView i = icon(res, th.text); i.setPadding(dp(11), dp(11), dp(11), dp(11));
        android.graphics.drawable.GradientDrawable g = round(Color.TRANSPARENT, dp(24)); g.setStroke(dp(1), th.line);
        i.setBackground(g);
        f.addView(i, new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER));
        f.setContentDescription(description); f.setOnClickListener(v -> then(run));
        return f;
    }
    private View tile(int res, String title, Runnable run) {
        LinearLayout l = column(); l.setGravity(Gravity.CENTER); l.setBackground(round(th.card, dp(18)));
        l.setPadding(dp(6), dp(15), dp(6), dp(13));
        l.addView(icon(res, th.text), lp(dp(26), dp(26), 0));
        TextView t = oneLine(title, 13, th.text); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(10), 0, 0);
        l.addView(t, lp(-1, -2, 0));
        l.setOnClickListener(v -> then(run));
        return l;
    }
    private View wide(int res, String title, Runnable run) {
        LinearLayout l = line(); l.setBackground(round(th.card, dp(18))); l.setPadding(dp(18), dp(15), dp(10), dp(15));
        l.addView(icon(res, th.text), margins(dp(24), dp(24), 0, 0, 14, 0));
        l.addView(oneLine(title, 15, th.text), lp(0, -2, 1));
        l.setOnClickListener(v -> then(run));
        return l;
    }
    private GridLayout tiles(int columns, View... views) {
        GridLayout g = new GridLayout(this); g.setColumnCount(columns); g.setPadding(dp(14), dp(8), dp(14), dp(8));
        int w = (getResources().getDisplayMetrics().widthPixels - dp(28)) / columns;
        for (View v : views) {
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = w - dp(12); p.setMargins(dp(6), dp(6), dp(6), dp(6));
            g.addView(v, p);
        }
        return g;
    }
    private View tool(int res, String title, boolean on, Runnable run) {
        LinearLayout l = column(); l.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView i = icon(res, th.text); i.setBackground(round(th.card, dp(20))); i.setPadding(dp(15), dp(15), dp(15), dp(15));
        l.addView(i, lp(dp(56), dp(56), 0));
        TextView t = label(title, 12, th.text); t.setGravity(Gravity.CENTER); t.setMaxLines(2); t.setMinLines(2); t.setPadding(dp(1), dp(6), dp(1), 0);
        l.addView(t, lp(-1, -2, 0));
        l.setAlpha(on ? 1f : 0.45f);
        l.setContentDescription(title);
        l.setOnClickListener(v -> then(run));
        return l;
    }
    private GridLayout tools(View... views) {
        GridLayout g = new GridLayout(this); g.setColumnCount(5); g.setPadding(dp(8), dp(14), dp(8), dp(6));
        int w = (getResources().getDisplayMetrics().widthPixels - dp(16)) / 5;
        for (View v : views) { GridLayout.LayoutParams p = new GridLayout.LayoutParams(); p.width = w; p.bottomMargin = dp(10); g.addView(v, p); }
        return g;
    }
    private void share(String url) {
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), "Paylaş"));
    }
    private void openWith(String url) {
        if (!isWeb(url)) { toast("Bu sayfa başka uygulamada açılamaz"); return; }
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Birlikte aç"));
    }
    private void translate(Tab t) {
        if (t.offline != null) { toast("Çevrimdışı sayfa çevrilemez"); return; }
        ask().setMessage("Sayfanın adresi Google Çeviri'ye gönderilsin mi?").setPositiveButton("Çevir", (d, w) ->
            open("https://translate.google.com/translate?sl=auto&tl=tr&u=" + Uri.encode(t.url))).setNegativeButton("Vazgeç", null).show();
    }
    private void print(Tab t) {
        android.print.PrintManager p = (android.print.PrintManager) getSystemService(PRINT_SERVICE);
        if (p == null || t.web == null) { toast("Yazdırılamıyor"); return; }
        picking = true;
        p.print(t.title, t.web.createPrintDocumentAdapter(t.title), null);
        picking = false;
    }
    private void editPage(Tab t) {
        if (t.offline != null) { toast("Çevrimdışı sayfa düzenlenemez"); return; }
        t.editing = !t.editing;
        t.web.evaluateJavascript("document.designMode='" + (t.editing ? "on" : "off") + "'", null);
        toast(t.editing ? "Yazıya dokunup değiştir. Değişiklik yalnızca ekranında görünür." : "Düzenleme kapatıldı");
    }
    private static final String[][] ASK = {{"", "Sor"}, {"allow", "İzin ver"}, {"block", "Engelle"}};

    /** Kilit simgesiyle açılan site paneli. */
    @Override void showSitePanel(Tab t) {
        String host = t.url.isEmpty() ? null : Uri.parse(t.url).getHost();
        if (host == null || t.web == null || t.offline != null) { toast("Bu sayfa için ayar yok"); return; }
        boolean secure = t.url.startsWith("https://");
        LinearLayout l = column(); l.setPadding(dp(16), dp(18), dp(16), dp(20));
        LinearLayout head = line();
        ImageView globe = icon(R.drawable.i_globe, th.text); globe.setPadding(dp(14), dp(14), dp(14), dp(14));
        globe.setBackground(round(th.card, dp(18)));
        head.addView(globe, lp(dp(54), dp(54), 0));
        LinearLayout names = column(); names.setPadding(dp(16), 0, 0, 0);
        names.addView(bold(host, 20));
        names.addView(label(secure ? "Bağlantı şifreli (HTTPS)" : "Bağlantı şifreli değil", 13, th.dim));
        head.addView(names, lp(0, -2, 1));
        l.addView(head);

        heading(l, "İzinler");
        List<View> cards = new ArrayList<>();
        cards.add(siteCard(t, host, R.drawable.i_camera, "KAMERA", "camera", ASK, false));
        cards.add(siteCard(t, host, R.drawable.i_mic, "MİKROFON", "mic", ASK, false));
        cards.add(siteCard(t, host, R.drawable.i_pin, "KONUM", "location", ASK, false));
        cards.add(siteCard(t, host, R.drawable.i_download, "İNDİRMELER", "download",
            new String[][]{{"", "Varsayılan"}, {"allow", "Sormadan indir"}, {"block", "Engelle"}}, false));
        grid(l, cards);

        heading(l, "Site ayarları");
        cards = new ArrayList<>();
        cards.add(siteCard(t, host, R.drawable.i_shield, "REKLAMLAR", "ads",
            new String[][]{{"", "Varsayılan"}, {"block", "Engelle"}, {"allow", "İzin ver"}}, true));
        cards.add(siteCard(t, host, R.drawable.i_image, "RESİMLER", "images",
            new String[][]{{"", "Varsayılan"}, {"allow", "Göster"}, {"block", "Gizle"}}, true));
        cards.add(siteCard(t, host, R.drawable.i_popup, "AÇILIR PENCERE", "popup",
            new String[][]{{"", "Varsayılan"}, {"allow", "İzin ver"}, {"block", "Engelle"}}, false));
        cards.add(siteCard(t, host, R.drawable.i_desktop, "CİHAZ MODU", "device",
            new String[][]{{"", "Varsayılan"}, {"mobile", "Mobil"}, {"desktop", "Masaüstü"}}, true));
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO))
            cards.add(siteCard(t, host, R.drawable.i_headset, "SES", "audio",
                new String[][]{{"", "Varsayılan"}, {"allow", "Açık"}, {"block", "Sessiz"}}, false));
        cards.add(siteCard(t, host, R.drawable.i_openwith, "UYGULAMA AÇMA", "open",
            new String[][]{{"", "Varsayılan"}, {"ask", "Sor"}, {"block", "Engelle"}}, false));
        cards.add(siteCard(t, host, R.drawable.i_code, "JAVASCRIPT", "js", new String[][]{{"", "Açık"}, {"block", "Kapalı"}}, true));
        cards.add(siteCard(t, host, R.drawable.i_cookie, "3. TARAF ÇEREZ", "cookies", new String[][]{{"", "Engelli"}, {"allow", "İzin ver"}}, true));
        grid(l, cards);

        heading(l, "SSL bilgileri");
        LinearLayout ssl = column(); ssl.setBackground(round(th.card, dp(20))); ssl.setPadding(dp(18), dp(8), dp(18), dp(14));
        android.net.http.SslCertificate c = secure ? t.web.getCertificate() : null;
        if (c == null) {
            TextView none = label(secure ? "Sertifika bilgisi alınamadı. Sayfayı yenileyip tekrar dene." : "Bu bağlantıda sertifika yok.", 14, th.dim);
            none.setPadding(0, dp(8), 0, 0); ssl.addView(none);
        } else {
            fact(ssl, "VEREN KURULUŞ", certificateName(c.getIssuedBy()));
            fact(ssl, "ADINA YAYINLANAN", certificateName(c.getIssuedTo()));
            java.text.DateFormat format = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, new Locale("tr"));
            if (c.getValidNotBeforeDate() != null) fact(ssl, "BAŞLANGIÇ", format.format(c.getValidNotBeforeDate()));
            if (c.getValidNotAfterDate() != null) fact(ssl, "SON GEÇERLİLİK", format.format(c.getValidNotAfterDate()));
        }
        l.addView(ssl);
        sheet(null, null, l);
    }
    private static String certificateName(android.net.http.SslCertificate.DName n) {
        if (n == null) return "—";
        String common = n.getCName(), organisation = n.getOName();
        if (common == null || common.isEmpty()) return organisation == null || organisation.isEmpty() ? "—" : organisation;
        return organisation == null || organisation.isEmpty() || organisation.equals(common) ? common : organisation + " (" + common + ")";
    }
    private void heading(LinearLayout l, String text) {
        TextView h = bold(text, 15); h.setPadding(dp(2), dp(22), 0, dp(10)); l.addView(h);
    }
    private void fact(LinearLayout l, String name, String value) {
        TextView n = bold(name, 12); n.setPadding(0, dp(10), 0, dp(2)); l.addView(n);
        l.addView(label(value, 14, th.dim));
    }
    /** Kartları ikişerli satırlara dizer. */
    private void grid(LinearLayout l, List<View> cards) {
        for (int i = 0; i < cards.size(); i += 2) {
            LinearLayout row = line();
            for (int j = 0; j < 2; j++) {
                View v = i + j < cards.size() ? cards.get(i + j) : new View(this);
                LinearLayout.LayoutParams p = lp(0, -1, 1);
                p.setMargins(j == 0 ? 0 : dp(5), 0, j == 0 ? dp(5) : 0, 0);
                row.addView(v, p);
            }
            // Alt boşluk satıra verilir; karta verilirse ortalama onu yukarı kaydırıp üstünü kırpar.
            l.addView(row, margins(-1, -2, 0, 0, 0, 10));
        }
    }
    private View siteCard(Tab t, String host, int image, String name, String key, String[][] options, boolean reload) {
        LinearLayout card = line(); card.setBackground(round(th.card, dp(18))); card.setPadding(dp(13), dp(13), dp(8), dp(13));
        card.addView(icon(image, th.text), lp(dp(22), dp(22), 0));
        LinearLayout texts = column(); texts.setPadding(dp(11), 0, 0, 0);
        texts.addView(bold(name, 12));
        TextView value = label("", 13, th.dim); texts.addView(value);
        card.addView(texts, lp(0, -2, 1));
        Runnable show = () -> {
            String now = sitePref(key, host), text = options[0][1];
            for (String[] o : options) if (o[0].equals(now)) text = o[1];
            value.setText(text); value.setTextColor(now.isEmpty() ? th.dim : Theme.ACCENT);
        };
        show.run();
        card.setOnClickListener(v -> {
            String now = sitePref(key, host);
            String[] titles = new String[options.length];
            for (int i = 0; i < options.length; i++) titles[i] = options[i][1] + (options[i][0].equals(now) ? "   ✓" : "");
            ask().setTitle(name).setMessage(host).setItems(titles, (d, i) -> {
                if (options[i][0].equals(sitePref(key, host))) return;
                setSitePref(key, host, options[i][0]); show.run();
                if (t.web == null) return;
                siteRules(t, t.web, t.url);
                // Kamera, mikrofon ve konum engellenince açık yayın da yenilemeyle kesilir.
                if (reload || options[i][0].equals("block")) t.web.reload();
            }).setNegativeButton("Vazgeç", null).show();
        });
        return card;
    }

    /** Kart görünümünde arama motoru seçimi. */
    @Override void showEngines() {
        LinearLayout l = column(); l.setPadding(dp(16), dp(14), dp(16), dp(10));
        String chosen = engineName();
        for (int i = 0; i < ENGINES.length; i++) {
            final int n = i;
            boolean on = ENGINES[i].equals(chosen);
            LinearLayout card = line(); card.setPadding(dp(16), dp(14), dp(16), dp(14));
            android.graphics.drawable.GradientDrawable background = round(th.card, dp(20));
            if (on) background.setStroke(dp(2), Theme.ACCENT);
            card.setBackground(background);
            TextView letter = bold(ENGINES[i].substring(0, 1), 18); letter.setGravity(Gravity.CENTER);
            letter.setTextColor(th.bg); letter.setBackground(round(th.text, dp(19)));
            card.addView(letter, lp(dp(38), dp(38), 0));
            LinearLayout texts = column(); texts.setPadding(dp(16), 0, 0, 0);
            texts.addView(label(ENGINES[i], 17, th.text));
            texts.addView(label(Uri.parse(ENGINE_URLS[i]).getHost(), 13, th.dim));
            card.addView(texts, lp(0, -2, 1));
            card.setSelected(on);
            card.setOnClickListener(v -> {
                store.setText("engine", ENGINE_URLS[n]); closeSheets(); refreshEngine(); toast(ENGINES[n] + " seçildi");
            });
            l.addView(card, margins(-1, -2, 0, 0, 0, 10));
        }
        sheet("Arama motoru", null, l);
    }
    private void showTextSize() {
        LinearLayout l = column(); l.setPadding(dp(18), dp(14), dp(18), dp(20));
        TextView value = bold("%" + store.text("zoom", "100"), 28); value.setGravity(Gravity.CENTER);
        l.addView(value, lp(-1, -2, 0));
        SeekBar bar = new SeekBar(this); bar.setMax(20); bar.setProgress((Integer.parseInt(store.text("zoom", "100")) - 50) / 5);
        bar.setProgressTintList(ColorStateList.valueOf(Theme.ACCENT)); bar.setThumbTintList(ColorStateList.valueOf(Theme.ACCENT));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                String z = String.valueOf(50 + p * 5); value.setText("%" + z); store.setText("zoom", z); applySettings();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        l.addView(bar, margins(-1, -2, 0, 16, 0, 0));
        sheet("Yazı Boyutu", null, l);
    }
    private void pinPage(Tab t) {
        if (!isWeb(t.url) || t.offline != null) { toast("Bu sayfa eklenemez"); return; }
        if (!Shortcuts.pinPage(this, myId, me, t.title, t.url)) toast("Ana ekran uygulaman simge eklemeyi desteklemiyor");
    }

    // ---------- Media Sniffer ----------
    private static final java.util.concurrent.ExecutorService PROBES = java.util.concurrent.Executors.newFixedThreadPool(3);
    private Hls.Headers headersFor(Tab t, Media m) {
        CookieManager jar = cookies(t.incognito);
        return url -> {
            Map<String, String> h = new HashMap<>();
            String c = jar.getCookie(url);
            if (c != null) h.put("Cookie", c);
            if (m.referer != null) h.put("Referer", m.referer);
            if (m.agent != null) h.put("User-Agent", m.agent);
            return h;
        };
    }
    /** M3U8 içeriğini arka planda okur. Başarısız olanlar liste yeniden açılınca tekrar denenir. */
    private void inspect(Tab t, Media m, Runnable done) {
        if (!m.type.equals("M3U8") || m.info != null || m.checking) return;
        m.checking = true;
        Hls.Headers headers = headersFor(t, m);
        PROBES.execute(() -> {
            StreamInfo result = null;
            try { result = StreamInfo.analyze(m.url, headers); }
            catch (java.io.IOException | RuntimeException ignored) {}
            StreamInfo info = result;
            runOnUiThread(() -> { m.info = info; m.checking = false; done.run(); });
        });
    }
    /** Ana listenin verdiği bilgi, parçadan yapılan tahminden önceliklidir. */
    private static StreamInfo.Kind kindOf(Tab t, Media m) {
        for (Media other : t.media) {
            if (other.info == null) continue;
            StreamInfo.Kind k = other.info.children.get(m.url);
            if (k != null) return k;
        }
        if (m.info != null) return m.info.kind;
        return m.type.matches("MP3|M4A|AAC|OGG|FLAC|AUDIO") ? StreamInfo.Kind.AUDIO : StreamInfo.Kind.UNKNOWN;
    }
    private static boolean isVariant(Tab t, Media m) {
        for (Media other : t.media) if (other != m && other.info != null && other.info.children.containsKey(m.url)) return true;
        return false;
    }
    /** Küçük sayı üstte: ana link, kısa video, alt kalite listesi, türü belirsiz, sessiz, yalnızca ses. */
    private static int rankOf(Tab t, Media m) {
        StreamInfo.Kind k = kindOf(t, m);
        if (k == StreamInfo.Kind.UNKNOWN) return 3;
        if (k == StreamInfo.Kind.VIDEO) return 4;
        if (k == StreamInfo.Kind.AUDIO) return 5;
        if (isVariant(t, m)) return 2;
        boolean brief = m.info != null && !m.info.live && m.info.seconds > 0 && m.info.seconds < 90;
        return brief ? 1 : 0;
    }
    /** Ana link, alt listelerinden biri istendiğinde de kullanılmış sayılır. */
    private static long usedAt(Tab t, Media m) {
        long time = m.time;
        if (m.info != null)
            for (Media other : t.media) if (m.info.children.containsKey(other.url)) time = Math.max(time, other.time);
        return time;
    }
    private static int heightOf(Tab t, Media m) {
        if (m.info != null && !m.info.heights.isEmpty()) return m.info.heights.first();
        for (Media other : t.media) {
            Integer h = other.info == null ? null : other.info.childHeights.get(m.url);
            if (h != null) return h;
        }
        return 0;
    }
    private String describe(Tab t, Media m) {
        List<String> parts = new ArrayList<>();
        if (m.info != null && !m.info.heights.isEmpty()) {
            StringBuilder q = new StringBuilder();
            for (int h : m.info.heights) q.append(q.length() > 0 ? " / " : "").append(h).append('p');
            parts.add(q.toString());
        } else if (heightOf(t, m) > 0) parts.add(heightOf(t, m) + "p");
        if (m.info != null) {
            if (m.info.live) parts.add("canlı");
            else if (m.info.seconds > 0) parts.add(android.text.format.DateUtils.formatElapsedTime(m.info.seconds));
            if (m.info.encrypted) parts.add("şifreli");
        }
        return android.text.TextUtils.join(" • ", parts);
    }
    private void fillMedia(Tab t, LinearLayout cards) {
        cards.removeAllViews();
        List<Media> sorted = new ArrayList<>(t.media);
        // Önce ana linkler; aralarında en son oynatılan üstte. Kısa reklamlar onların altında kalır.
        Map<Media, Integer> ranks = new HashMap<>();
        Map<Media, Long> used = new HashMap<>();
        for (Media m : sorted) { ranks.put(m, rankOf(t, m)); used.put(m, usedAt(t, m)); }
        Collections.sort(sorted, (x, y) -> {
            int c = Integer.compare(ranks.get(x), ranks.get(y));
            return c != 0 ? c : Long.compare(used.get(y), used.get(x));
        });
        boolean first = true;
        for (Media m : sorted) {
            StreamInfo.Kind kind = kindOf(t, m);
            boolean best = first && ranks.get(m) == 0;
            first = false;
            String name = m.checking && kind == StreamInfo.Kind.UNKNOWN ? "İnceleniyor…"
                : kind == StreamInfo.Kind.MASTER ? "Ana link" : kind == StreamInfo.Kind.BOTH ? "Video + ses"
                : kind == StreamInfo.Kind.VIDEO ? "Sessiz video" : kind == StreamInfo.Kind.AUDIO ? "Yalnızca ses"
                : m.type.equals("M3U8") ? "Türü belirlenemedi" : "Medya";
            LinearLayout c = column();
            android.graphics.drawable.GradientDrawable background = round(th.card, dp(22));
            if (best) background.setStroke(dp(2), Theme.ACCENT);
            c.setBackground(background); c.setPadding(dp(14), dp(6), dp(6), dp(14));
            LinearLayout head = line();
            head.addView(icon(R.drawable.i_sniffer, th.text), lp(dp(20), dp(20), 0));
            LinearLayout when = column(); when.setPadding(dp(8), 0, dp(4), 0);
            TextView type = bold(m.type, 14); type.setSingleLine(true); when.addView(type);
            when.addView(oneLine(String.valueOf(android.text.format.DateUtils.getRelativeTimeSpanString(m.time, System.currentTimeMillis(), 1000)), 11, th.dim));
            head.addView(when, lp(0, -2, 1));
            head.addView(headButton(R.drawable.i_play, "Oynat", v -> choosePlayer(t, m)), lp(dp(38), dp(44), 0));
            head.addView(headButton(R.drawable.i_copy, "Kopyala", v -> copy(m.url)), lp(dp(38), dp(44), 0));
            head.addView(headButton(R.drawable.i_share, "Paylaş", v -> share(m.url)), lp(dp(38), dp(44), 0));
            head.addView(headButton(R.drawable.i_download, "İndir", v -> downloadMedia(t, m)), lp(dp(38), dp(44), 0));
            String suffix = kind == StreamInfo.Kind.VIDEO ? " • görüntü" : kind == StreamInfo.Kind.AUDIO ? " • ses" : "";
            head.addView(links().button(t, m, suffix), lp(dp(38), dp(44), 0));
            c.addView(head);
            String detail = describe(t, m);
            TextView what = bold((best ? "★ Önerilen • " : "") + name, 15);
            if (best) what.setTextColor(Theme.ACCENT);
            what.setPadding(0, dp(2), dp(8), 0); c.addView(what);
            if (!detail.isEmpty()) c.addView(label(detail, 13, th.dim));
            if (m.sources != 0) c.addView(label("Bulan: " + MediaDetect.foundBy(m.sources), 12, th.dim));
            TextView u = label(m.url, 13, th.dim); u.setMaxLines(3); u.setEllipsize(android.text.TextUtils.TruncateAt.END);
            u.setPadding(0, dp(4), dp(8), 0); c.addView(u);
            cards.addView(c, margins(-1, -2, 0, 0, 0, 12));
        }
    }

    private ImageView headButton(int res, String description, View.OnClickListener click) {
        ImageView i = iconButton(res, description, click); i.setPadding(dp(8), dp(10), dp(8), dp(10)); return i;
    }

    @Override void showSniffer() {
        Tab t = tab();
        LinearLayout l = column(); l.setPadding(dp(16), dp(12), dp(16), dp(18));
        LinearLayout cards = column();
        l.addView(cards);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> fillMedia(t, cards);
        fill[0].run();
        if (t.media.isEmpty()) {
            l.addView(empty("Medya bulunamadı.\nSayfayı yenile, videoyu oynat ve yeniden aç."));
            TextView info = label("Tanı: " + t.requests + " ağ isteği incelendi • Sayfa içi yakalama: " + (pageHookSupported() ? "açık" : "bu WebView desteklemiyor"), 12, th.dim);
            info.setGravity(Gravity.CENTER); l.addView(info);
        }
        Dialog shown = sheet("Media Sniffer", t.media.isEmpty() ? null : t.media.size() + " medya adresi", l,
            iconButton(R.drawable.i_reload, "Listeyi yenile", v -> { closeSheets(); showSniffer(); }),
            iconButton(R.drawable.i_trash, "Listeyi temizle", v -> { t.media.clear(); t.checked.clear(); refreshBar(); closeSheets(); showSniffer(); }));
        for (Media m : new ArrayList<>(t.media)) inspect(t, m, () -> { if (shown.isShowing()) fill[0].run(); });
    }
    private static final int REQ_PLAYER = 40;
    void choosePlayer(Tab t, Media m) {
        ask().setTitle("Nasıl oynatılsın?")
            .setItems(new String[]{"Sparky Player", "Başka bir uygulamada"}, (d, i) -> { if (i == 0) playHere(t, m); else play(m); })
            .setNegativeButton("Vazgeç", null).show();
    }
    private void playHere(Tab t, Media m) {
        // Kendi oynatıcımız açılırken tarayıcı kilitlenmesin.
        picking = true;
        startActivityForResult(new Intent(this, PlayerActivity.class)
            .putExtra("url", m.url).putExtra("type", m.type).putExtra("referer", m.referer).putExtra("agent", m.agent)
            .putExtra("title", t.title).putExtra("browser", myId).putExtra("incognito", t.incognito).putExtra("locked", me.has("pass")), REQ_PLAYER);
    }
    /** Harici oynatıcıda açar. Çerezler başka uygulamaya verilmez. */
    private void play(Media m) {
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(m.url),
            m.type.equals("M3U8") ? "application/x-mpegURL" : m.type.equals("MPD") ? "application/dash+xml"
            : m.type.matches("MP3|M4A|AAC|OGG|FLAC") ? "audio/*" : "video/*");
        List<String> headers = new ArrayList<>();
        if (m.referer != null) { headers.add("Referer"); headers.add(m.referer); }
        if (m.agent != null) { headers.add("User-Agent"); headers.add(m.agent); }
        // MX Player ve uyumlu oynatıcılar bu ek bilgiyi okur.
        i.putExtra("headers", headers.toArray(new String[0]));
        try { startActivity(Intent.createChooser(i, "Oynatıcı seç")); }
        catch (ActivityNotFoundException e) { toast("Video oynatıcı bulunamadı"); }
    }
    private void downloadMedia(Tab t, Media m) {
        if (m.type.equals("MPD")) { toast("MPD (DASH) indirme henüz desteklenmiyor"); return; }
        if (!m.type.equals("M3U8")) { askDownload(t, m.url, m.agent, null, null, m.referer); return; }
        ask().setTitle("M3U8 indirilsin mi?").setMessage("Yalnızca şifresiz ve canlı olmayan videolar indirilebilir. İndirme hakkın olan içerikleri indir.")
            .setPositiveButton("İndir", (d, w) -> {
                if (!storageAllowed()) return;
                HlsDownload.start(this, store, myId, m.url, headersFor(t, m), !t.incognito);
            }).setNegativeButton("Vazgeç", null).show();
    }
    boolean storageAllowed() {
        if (Build.VERSION.SDK_INT >= 29 || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return true;
        requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
        toast("İzin verdikten sonra yeniden dene");
        return false;
    }

    private void makeDefault() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager r = getSystemService(RoleManager.class);
                if (r.isRoleHeld(RoleManager.ROLE_BROWSER)) { toast("Zaten varsayılan tarayıcı"); return; }
            }
            picking = true;
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
            picking = false;
        } catch (ActivityNotFoundException e) { picking = false; toast("Telefon ayarlarından seçebilirsin"); }
    }

    // ---------- Sekmeler ----------
    @Override void showTabs() {
        GridLayout g = new GridLayout(this); g.setColumnCount(2); g.setPadding(dp(10), dp(8), dp(10), dp(14));
        int w = (getResources().getDisplayMetrics().widthPixels - dp(20)) / 2;
        for (int i = 0; i < tabs.size(); i++) {
            final int n = i; Tab t = tabs.get(i);
            LinearLayout card = column();
            android.graphics.drawable.GradientDrawable bg = round(th.card, dp(16));
            bg.setStroke(dp(i == current ? 2 : 1), i == current ? th.text : th.line);
            card.setBackground(bg); card.setPadding(dp(4), dp(2), dp(4), dp(6));
            LinearLayout head = line(); head.setPadding(dp(8), 0, 0, 0);
            head.addView(icon(t.incognito ? R.drawable.i_incognito : t.url.isEmpty() ? R.drawable.i_home : R.drawable.i_globe, th.text), lp(dp(18), dp(18), 0));
            TextView title = oneLine(t.url.isEmpty() ? (t.incognito ? "Gizli" : "Ev") : t.title, 13, th.text); title.setPadding(dp(8), 0, 0, 0);
            head.addView(title, lp(0, -2, 1));
            head.addView(iconButton(R.drawable.i_close, "Sekmeyi kapat", v -> { closeSheets(); closeTab(n); showTabs(); }), lp(dp(38), dp(38), 0));
            card.addView(head);
            ImageView shot = new ImageView(this); shot.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (t.thumb != null) shot.setImageBitmap(t.thumb);
            shot.setBackgroundColor(th.bg);
            card.addView(shot, lp(-1, dp(176), 0));
            card.setOnClickListener(v -> { closeSheets(); capture(); select(n); });
            GridLayout.LayoutParams p = new GridLayout.LayoutParams(); p.width = w - dp(14); p.setMargins(dp(7), dp(7), dp(7), dp(7));
            g.addView(card, p);
        }
        sheet("Sekmeler", null, g,
            iconButton(R.drawable.i_plus, "Yeni sekme", v -> { closeSheets(); addTab("", false); }),
            iconButton(R.drawable.i_incognito, "Yeni gizli sekme", v -> { closeSheets(); addTab("", true); }),
            iconButton(R.drawable.i_history, "Kapatılan sekmeler", v -> { closeSheets(); showLinks("closed_", "Kapatılan sekmeler"); }),
            iconButton(R.drawable.i_trash, "Tümünü kapat", v -> ask().setMessage("Tüm sekmeler kapatılsın mı?")
                .setPositiveButton("Kapat", (d, x) -> { closeSheets(); closeAllTabs(); }).setNegativeButton("Vazgeç", null).show()));
    }

    // ---------- Browser++ ----------
    private void showBrowsers() {
        closeSheets();
        LinearLayout l = column(); l.setPadding(dp(18), dp(10), dp(18), dp(20));
        JSONObject mine = store.browser(myId);
        if (mine != null) l.addView(browserCard(mine, true));
        l.addView(label("Tarayıcılarınız", 16, th.dim), margins(-1, -2, 2, 18, 0, 10));
        JSONArray a = store.browsers(); int others = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject b = a.optJSONObject(i);
            if (b.optString("id").equals(myId)) continue;
            others++; l.addView(browserCard(b, false));
        }
        if (others == 0) {
            LinearLayout info = column(); info.setPadding(dp(8), dp(10), dp(8), dp(10));
            android.graphics.drawable.GradientDrawable g = round(Color.TRANSPARENT, dp(22)); g.setStroke(dp(1), th.text); info.setBackground(g);
            info.addView(item(R.drawable.i_user, "Aynı sitede birden fazla hesap kullan", null, null, null));
            info.addView(item(R.drawable.i_key, "Tarayıcını parola ile koru", null, null, null));
            info.addView(item(R.drawable.i_palette, "Temayı ve simgeyi özelleştir", null, null, null));
            l.addView(info);
        }
        sheet("Browser++", "Tek Uygulama • Birden Çok Tarayıcı", l, pill("+ Yeni Tarayıcı", Theme.ACCENT, Color.WHITE, v -> createBrowser()));
    }
    private View browserCard(JSONObject b, boolean active) {
        String id = b.optString("id");
        LinearLayout card = column();
        android.graphics.drawable.GradientDrawable bg = round(th.card, dp(22));
        if (active) bg.setStroke(dp(2), Theme.ACCENT);
        card.setBackground(bg);
        LinearLayout top = line(); top.setPadding(dp(16), dp(18), dp(8), dp(18));
        top.addView(avatar(b, 58));
        TextView name = label(b.optString("name") + (b.has("pass") ? "  🔒" : ""), 18, th.text); name.setPadding(dp(16), 0, 0, 0);
        top.addView(name, lp(0, -2, 1));
        top.addView(iconButton(R.drawable.i_more, "Seçenekler", v -> guard(b, () -> showOptions(id))), lp(dp(44), dp(44), 0));
        card.addView(top); card.addView(divider());
        int count = active ? tabs.size() : store.list("tabs_" + id).length();
        LinearLayout foot = line(); foot.setPadding(0, dp(12), 0, dp(12));
        foot.addView(stat(R.drawable.i_tabs, count + " sekme"), lp(0, -2, 1));
        View mid = new View(this); mid.setBackgroundColor(th.line); foot.addView(mid, lp(dp(1), dp(22), 0));
        foot.addView(stat(R.drawable.i_user, active ? "Aktif" : OPEN.containsKey(id) ? "Açık" : count == 0 ? "Yeni Tarayıcı" : "Geç"), lp(0, -2, 1));
        card.addView(foot);
        // Parolalı tarayıcı kendi kilit ekranını gösterir.
        card.setOnClickListener(v -> { if (!active) { closeSheets(); launch(id); } });
        card.setLayoutParams(margins(-1, -2, 0, 0, 0, 12));
        return card;
    }
    private void launch(String id) { saveTabs(); startActivity(Router.intentFor(this, id, null)); }

    private View stat(int res, String text) {
        LinearLayout l = line(); l.setGravity(Gravity.CENTER);
        l.addView(icon(res, th.dim), margins(dp(20), dp(20), 0, 0, 10, 0));
        l.addView(label(text, 14, th.dim));
        return l;
    }
    /** İçinde satır veya alan bulunan yuvarlak köşeli kart. */
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = column(); c.setBackground(round(th.card, dp(22)));
        parent.addView(c, margins(-1, -2, 16, 6, 16, 8));
        return c;
    }
    private LinearLayout cardField(LinearLayout parent, int res, EditText e) {
        LinearLayout c = card(parent); c.setOrientation(LinearLayout.HORIZONTAL); c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(16), dp(6), dp(12), dp(6));
        c.addView(icon(res, th.text), margins(dp(22), dp(22), 0, 0, 12, 0));
        e.setBackground(null); e.setPadding(0, dp(12), 0, dp(12));
        c.addView(e, lp(0, -2, 1));
        return c;
    }
    /** Alt tarafında İptal ve onay düğmesi olan kartlı panel. save false dönerse panel açık kalır. */
    private Dialog formSheet(String title, String subtitle, LinearLayout body, String action, Save save, View... headActions) {
        LinearLayout buttons = line(); buttons.setPadding(dp(16), dp(10), dp(16), dp(18));
        Dialog[] d = new Dialog[1];
        buttons.addView(pill("İptal", th.card, th.text, v -> d[0].dismiss()), lp(0, dp(52), 1));
        LinearLayout.LayoutParams p = lp(0, dp(52), 1); p.setMargins(dp(12), 0, 0, 0);
        buttons.addView(pill(action, Theme.ACCENT, Color.WHITE, v -> { if (save.run()) d[0].dismiss(); }), p);
        body.addView(buttons);
        d[0] = sheet(title, subtitle, body, headActions);
        return d[0];
    }

    /** Ad + ikon seçtirir; kaydedince ana ekrana simge eklemeyi önerir. */
    private void createBrowser() {
        JSONObject draft = Store.newBrowser(Store.newId(), "", "b1", Avatar.BLACK);
        EditText name = field("Tarayıcı adı", "", PLAIN);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        Dialog[] open = new Dialog[1];
        open[0] = pickAvatar(draft, name, "Yeni Tarayıcı", "Oluştur", () -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) { toast("Geçerli bir ad yaz"); return false; }
            Store.set(draft, "name", n);
            store.putBrowser(draft);
            open[0].dismiss();
            showBrowsers();
            offerShortcut(draft);
            return true;
        });
    }
    private void offerShortcut(JSONObject b) {
        LinearLayout l = column(); l.setPadding(0, dp(8), 0, 0);
        LinearLayout c = card(l); c.setGravity(Gravity.CENTER_HORIZONTAL); c.setPadding(dp(16), dp(20), dp(16), dp(18));
        c.addView(avatar(b, 76));
        TextView t = label("Telefon ekranına kendi adı ve ikonuyla simge eklensin mi?", 15, th.text);
        t.setGravity(Gravity.CENTER); t.setPadding(0, dp(14), 0, 0); c.addView(t);
        formSheet(b.optString("name") + " hazır", null, l, "Ana ekrana ekle", () -> { pin(b); return true; });
    }
    private interface Save { boolean run(); }
    private Dialog pickAvatar(JSONObject draft, EditText name, String title, String action, Save save) {
        LinearLayout l = column(); l.setPadding(0, dp(8), 0, 0);
        int width = getResources().getDisplayMetrics().widthPixels;

        LinearLayout hero = card(l); hero.setGravity(Gravity.CENTER_HORIZONTAL); hero.setPadding(dp(16), dp(18), dp(16), dp(14));
        ImageView preview = new ImageView(this);
        hero.addView(preview, lp(dp(84), dp(84), 0));
        if (name != null) cardField(l, R.drawable.i_edit, name);

        l.addView(label("Simge", 14, th.dim), margins(-1, -2, 24, 8, 16, 0));
        LinearLayout iconCard = card(l);
        GridLayout g = new GridLayout(this); g.setColumnCount(6); g.setPadding(dp(6), dp(8), dp(6), dp(8));
        int cell = (width - dp(44)) / 6;
        List<ImageView> iconViews = new ArrayList<>();
        List<View> colorViews = new ArrayList<>();
        Runnable refresh = () -> {
            preview.setImageBitmap(Avatar.rounded(this, draft, dp(84)));
            boolean image = !draft.optString("image").isEmpty();
            for (int i = 0; i < iconViews.size(); i++) {
                boolean on = !image && Avatar.ICONS[i].equals(Avatar.iconOf(draft));
                iconViews.get(i).setBackground(round(on ? th.text : th.bg, dp(15)));
                iconViews.get(i).setImageTintList(ColorStateList.valueOf(on ? th.bg : th.text));
            }
            for (int i = 0; i < colorViews.size(); i++) {
                android.graphics.drawable.GradientDrawable dot = round(Avatar.COLORS[i], dp(16));
                boolean on = !image && Avatar.COLORS[i] == Avatar.colorOf(draft);
                dot.setStroke(dp(on ? 3 : 1), on ? Theme.ACCENT : 0x66888888);
                colorViews.get(i).setBackground(dot);
            }
        };
        for (String id : Avatar.ICONS) {
            ImageView t = icon(Avatar.drawable(id), th.text);
            int pad = dp(id.startsWith("a") ? 7 : 11); t.setPadding(pad, pad, pad, pad);
            t.setContentDescription("Simge " + id);
            t.setOnClickListener(v -> {
                // Eski kayıtta renk geçersizse siyaha sabitlenir.
                Store.set(draft, "color", Avatar.colorOf(draft)); Store.set(draft, "avatar", id); draft.remove("image"); refresh.run();
            });
            iconViews.add(t);
            FrameLayout f = new FrameLayout(this); f.addView(t, new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER));
            g.addView(f, new ViewGroup.LayoutParams(cell, dp(54)));
        }
        iconCard.addView(g);

        l.addView(label("İkon rengi", 14, th.dim), margins(-1, -2, 24, 8, 16, 0));
        LinearLayout colors = card(l); colors.setOrientation(LinearLayout.HORIZONTAL); colors.setPadding(dp(6), dp(8), dp(6), dp(8));
        for (int c : Avatar.COLORS) {
            View dot = new View(this); dot.setContentDescription("İkon rengi");
            dot.setOnClickListener(v -> { Store.set(draft, "avatar", Avatar.iconOf(draft)); Store.set(draft, "color", c); draft.remove("image"); refresh.run(); });
            colorViews.add(dot);
            FrameLayout f = new FrameLayout(this); f.addView(dot, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
            colors.addView(f, lp(0, dp(44), 1));
        }
        card(l).addView(item(R.drawable.i_image, "Galeriden resim seç", "Kendi ikonunu kullan", null,
            v -> chooseImage(file -> { Store.set(draft, "image", file); refresh.run(); })));
        refresh.run();
        return formSheet(title, null, l, action, save);
    }
    private void chooseImage(Consumer<String> done) {
        imagePicked = done; picking = true;
        try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_IMAGE); }
        catch (ActivityNotFoundException e) { picking = false; toast("Resim seçici bulunamadı"); }
    }
    /** Sistem dosya seçicisi; uygulama silinip yeniden kurulsa da eski yedek seçilebilir. */
    void chooseBackup() {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        if (Build.VERSION.SDK_INT >= 26) open.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
            Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2FSparky%20browser"));
        picking = true;
        try { startActivityForResult(open, REQ_BACKUP); }
        catch (ActivityNotFoundException e) { picking = false; toast("Dosya seçici bulunamadı"); }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_BACKUP) {
            picking = false;
            if (res == RESULT_OK && data != null && data.getData() != null) links().restore(data.getData());
            return;
        }
        if (req == REQ_PLAYER) {
            picking = false;
            // Parolalı tarayıcıda oynatıcıdan ayrılındıysa yeniden kilitle.
            if (res == PlayerActivity.LEFT) lockNow();
            return;
        }
        if (req != REQ_IMAGE) { super.onActivityResult(req, res, data); return; }
        picking = false;
        if (res != RESULT_OK || data == null || data.getData() == null || imagePicked == null) return;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(data.getData())) { BitmapFactory.decodeStream(in, null, o); }
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > 1024) sample *= 2;
            o.inJustDecodeBounds = false; o.inSampleSize = sample;
            Bitmap b;
            try (InputStream in = getContentResolver().openInputStream(data.getData())) { b = BitmapFactory.decodeStream(in, null, o); }
            if (b == null) { toast("Resim okunamadı"); return; }
            String name = "avatar_" + System.currentTimeMillis() + ".png";
            try (OutputStream out = new FileOutputStream(Avatar.file(this, name))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
            imagePicked.accept(name);
        } catch (IOException | SecurityException e) { toast("Resim okunamadı"); }
    }
    private void pin(JSONObject b) {
        if (!Shortcuts.pin(this, b)) { toast("Ana ekran uygulaman simge eklemeyi desteklemiyor"); return; }
        if (Build.MANUFACTURER.equalsIgnoreCase("Xiaomi"))
            ask().setTitle("Simge görünmediyse").setMessage("Xiaomi/Redmi/POCO telefonlarda: Ayarlar → Uygulamalar → Sparky Browser → Diğer izinler → \"Ana ekran kısayolları\" iznini aç, sonra yeniden dene.")
                .setPositiveButton("Tamam", null).show();
    }
    private void showOptions(String id) {
        JSONObject b = store.browser(id);
        if (b == null) return;
        LinearLayout l = column(); l.setPadding(0, dp(6), 0, dp(12));
        l.addView(item(R.drawable.i_edit, "Yeniden adlandır", null, null, v -> rename(id)));
        l.addView(item(R.drawable.i_user, "Avatarı değiştir", null, null, v -> {
            closeSheets();
            JSONObject draft = store.browser(id);
            pickAvatar(draft, null, "Avatarı değiştir", "Kaydet", () -> { store.putBrowser(draft); changed(draft); showBrowsers(); return true; });
        }));
        l.addView(item(R.drawable.i_layers, "Kısayol oluştur", null, null, v -> { closeSheets(); pin(store.browser(id)); }));
        l.addView(item(R.drawable.i_key, b.has("pass") ? "Parolayı değiştir" : "Parolayı ayarla", null, null, v -> { closeSheets(); setPassword(id); }));
        if (b.has("pass")) l.addView(item(R.drawable.i_close, "Parolayı kaldır", null, null, v -> {
            JSONObject x = store.browser(id); x.remove("pass"); x.remove("salt"); x.remove("hint"); store.putBrowser(x); changed(x); closeSheets(); toast("Parola kaldırıldı");
        }));
        if (!id.equals("main") && !id.equals(myId)) l.addView(item(R.drawable.i_trash, "Tarayıcıyı kaldır", null, null, v ->
            ask().setMessage("\"" + b.optString("name") + "\" ve verileri silinsin mi? İndirilen dosyalar kalır.")
                .setPositiveButton("Sil", (d, w) -> remove(id)).setNegativeButton("Vazgeç", null).show()));
        sheet("Seçenekler", b.optString("name"), l, avatar(b, 44));
    }
    /** Değişikliği açık pencereye ve ana ekran simgesine yansıt. */
    private void changed(JSONObject b) {
        Shortcuts.update(this, b);
        BrowserActivity open = OPEN.get(b.optString("id"));
        if (open != null) { open.me = b; open.describeTask(); }
    }
    private void rename(String id) {
        JSONObject b = store.browser(id);
        EditText e = field("Yeni ad", b.optString("name"), PLAIN);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        closeSheets();
        LinearLayout l = column(); l.setPadding(0, dp(8), 0, 0);
        cardField(l, R.drawable.i_edit, e);
        formSheet("Yeniden adlandır", null, l, "Kaydet", () -> {
            String n = e.getText().toString().trim();
            if (n.isEmpty()) { toast("Geçerli bir ad yaz"); return false; }
            JSONObject x = store.browser(id); Store.set(x, "name", n); store.putBrowser(x); changed(x);
            closeSheets(); showBrowsers();
            return true;
        }, avatar(b, 44));
    }
    private void remove(String id) {
        BrowserActivity open = OPEN.get(id);
        if (open != null) { OPEN.remove(id); open.finishAndRemoveTask(); }
        Shortcuts.disable(this, id);
        if (multiProfile) { JSONArray q = store.list("purge"); q.put(id); store.save("purge", q); }
        JSONArray off = store.list("off_" + id);
        for (int i = 0; i < off.length(); i++) new File(off.optJSONObject(i).optString("path")).delete();
        store.removeBrowser(id);
        purgeProfiles();
        showBrowsers(); toast("Tarayıcı silindi");
    }
    private void setPassword(String id) {
        EditText a = field("Yeni parola (en az 4 karakter)", "", SECRET), c = field("Parolayı tekrar yaz", "", SECRET);
        EditText hint = field("İpucu (isteğe bağlı)", "", PLAIN);
        LinearLayout l = column(); l.setPadding(0, dp(8), 0, 0);
        cardField(l, R.drawable.i_key, a); cardField(l, R.drawable.i_lock, c); cardField(l, R.drawable.i_edit, hint);
        formSheet("Parola", null, l, "Kaydet", () -> {
            String p = a.getText().toString();
            if (p.length() < 4 || !p.equals(c.getText().toString())) { toast("Parolalar kısa veya aynı değil"); return false; }
            JSONObject b = store.browser(id);
            Store.setPass(b, p, hint.getText().toString().trim()); store.putBrowser(b); changed(b); toast("Parola kaydedildi");
            return true;
        });
    }
    private void guard(JSONObject b, Runnable ok) {
        if (!b.has("pass")) { ok.run(); return; }
        EditText e = field("Parola", "", SECRET);
        String hint = b.optString("hint");
        LinearLayout l = column(); l.setPadding(0, dp(8), 0, 0);
        cardField(l, R.drawable.i_lock, e);
        formSheet(b.optString("name"), hint.isEmpty() ? null : "İpucu: " + hint, l, "Aç", () -> {
            if (!Store.checkPass(b, e.getText().toString())) { toast("Yanlış parola"); return false; }
            ok.run(); return true;
        }, avatar(b, 44));
    }
    @Override void showLock() {
        if (lockDialog != null && lockDialog.isShowing()) return;
        page.setVisibility(View.INVISIBLE);
        Dialog d = new Dialog(this, th.dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        EditText e = field("Parola", "", SECRET);
        String hint = me.optString("hint");
        LinearLayout center = line(); center.setGravity(Gravity.CENTER); center.addView(avatar(me, 84));
        TextView title = label(me.optString("name") + (hint.isEmpty() ? "" : "\nİpucu: " + hint), 18, th.text);
        title.setGravity(Gravity.CENTER); title.setPadding(0, dp(14), 0, dp(14));
        LinearLayout f = form(center, title, e, pill("Kilidi aç", Theme.ACCENT, Color.WHITE, v -> {
            if (Store.checkPass(me, e.getText().toString())) { d.dismiss(); locked = false; page.setVisibility(View.VISIBLE); }
            else toast("Yanlış parola");
        }));
        f.setGravity(Gravity.CENTER_VERTICAL); f.setBackgroundColor(th.bg);
        d.setContentView(f);
        d.setCancelable(false);
        d.setOnKeyListener((x, key, ev) -> { if (key == KeyEvent.KEYCODE_BACK) { moveTaskToBack(true); return true; } return false; });
        lockDialog = d; d.show();
    }
    @Override protected void onDestroy() {
        if (lockDialog != null) lockDialog.dismiss();
        if (linkList != null) linkList.close();
        super.onDestroy();
    }

    // ---------- Ayarlar ----------
    private LinearLayout section(LinearLayout parent, int res, String title) {
        LinearLayout head = line(); head.setPadding(dp(22), dp(20), dp(16), dp(10));
        head.addView(icon(res, th.text), margins(dp(22), dp(22), 0, 0, 12, 0));
        head.addView(bold(title, 15));
        parent.addView(head);
        LinearLayout card = column(); card.setBackground(round(th.card, dp(20)));
        parent.addView(card, margins(-1, -2, 16, 0, 16, 0));
        return card;
    }
    private void toggle(LinearLayout card, String key, boolean def, String title, String sub) {
        CheckBox c = new CheckBox(this); c.setChecked(store.flag(key, def)); c.setButtonTintList(ColorStateList.valueOf(th.text));
        c.setClickable(false);
        card.addView(item(0, title, sub, c, v -> {
            c.setChecked(!c.isChecked()); store.setFlag(key, c.isChecked()); applySettings();
        }));
    }
    private void showSettings() {
        LinearLayout l = column(); l.setPadding(0, 0, 0, dp(24));
        LinearLayout s = section(l, R.drawable.i_shield, "Mahremiyet");
        s.addView(item(0, "Verileri temizle", "Bu tarayıcının verilerini sil", null, v -> { closeSheets(); showBurn(); }));
        toggle(s, "vanish", false, "Kaybolma modu", "Tarayıcıyı kapatınca geçmiş, çerez ve site verilerini sil");
        toggle(s, "adblock", true, "Reklam engelleme", "Reklamları, izleyicileri ve sponsorlu kutuları engelle");
        long when = AdBlock.updatedAt(this);
        s.addView(item(0, "Filtre listelerini güncelle", AdBlock.ruleCount() + " alan adı kuralı • " + (when == 0 ? "listeler henüz inmedi"
                : android.text.format.DateUtils.getRelativeTimeSpanString(when, System.currentTimeMillis(), 60000)), null, v -> {
            toast("Listeler indiriliyor…");
            AdBlock.refresh(this, true, () -> toast(AdBlock.ruleCount() + " alan adı kuralı yüklü"));
        }));
        s = section(l, R.drawable.i_search, "Arama motoru");
        s.addView(item(0, "Arama motoru", engineName(), null, v -> { closeSheets(); showEngines(); }));
        s = section(l, R.drawable.i_palette, "Görünüm");
        s.addView(item(0, "Tema", "Bu tarayıcıya özel", null, v -> { closeSheets(); showThemes(); }));
        s.addView(item(0, "Metin boyutu", "%" + store.text("zoom", "100"), null, v -> {
            String[] z = {"80", "90", "100", "115", "130", "150"};
            ask().setTitle("Metin boyutu (%)").setItems(z, (d, i) -> { store.setText("zoom", z[i]); applySettings(); closeSheets(); showSettings(); }).show();
        }));
        toggle(s, "forcedark", false, "Karanlık sayfaları zorla", "Tema karanlıksa web sayfalarını da karart (destekleyen WebView'lerde)");
        toggle(s, "landscape", false, "Yatay tam ekran", "Tam ekrana geçince yan çevir");
        s = section(l, R.drawable.i_tabs, "Sekme ayarları");
        toggle(s, "recovery", true, "Kurtarma modu", "Kapatılan sekmeleri geri açabil");
        s = section(l, R.drawable.i_globe, "Gezinme");
        toggle(s, "noimg", false, "Resimleri yükleme", "Web sayfalarında resimleri engelle");
        toggle(s, "popups", false, "Açılır pencereleri sormadan engelle", "Kapalıyken başka siteye açılan pencereler için sorulur");
        toggle(s, "mute", false, "Sesi kapat", "Tüm siteleri sessize al (destekleyen WebView'lerde)");
        toggle(s, "external", true, "Dış uygulamaları aç", "Sitelerin sana sorarak uygulama açmasına izin ver");
        toggle(s, "zoomalways", false, "Her sayfada yakınlaştır", "Yakınlaştırma kısıtlamalarını aşmayı dene");
        s = section(l, R.drawable.i_download, "İndirme ayarları");
        toggle(s, "askdl", true, "İndirmeden önce sor", "Her indirmede onay iste");
        s = section(l, R.drawable.i_settings, "Diğerleri");
        s.addView(item(0, "Varsayılan tarayıcı yap", null, null, v -> makeDefault()));
        s.addView(item(0, "Hakkında", "Sparky Browser • TMDB bildirimi", null, v ->
            ask().setTitle("Hakkında").setMessage("Link listem'deki film ve dizi bilgileri ile afişler TMDB'den alınır.\n\n" + Titles.NOTICE)
                .setPositiveButton("Tamam", null).show()));
        sheet("Ayarlar", null, l);
    }

    // ---------- Hızlı yakma ----------
    private void showBurn() {
        LinearLayout l = column(); l.setPadding(0, dp(4), 0, dp(14));
        String[][] rows = {{"Geçmiş", "Bu tarayıcının tarama geçmişini sil"}, {"İzinler", "Kayıtlı konum izinlerini sil"},
            {"Sekmeler", "Açık tüm sekmeleri kapat"}, {"Çerezler", "Oturumlar kapanır"}, {"Depolama", "Site verileri ve önbellek"}};
        int[] icons = {R.drawable.i_history, R.drawable.i_shield, R.drawable.i_tabs, R.drawable.i_globe, R.drawable.i_file};
        CheckBox[] box = new CheckBox[rows.length];
        for (int i = 0; i < rows.length; i++) {
            CheckBox c = box[i] = new CheckBox(this); c.setClickable(false); c.setButtonTintList(ColorStateList.valueOf(th.text));
            l.addView(item(icons[i], rows[i][0], rows[i][1], c, v -> c.setChecked(!c.isChecked())));
        }
        if (!multiProfile) l.addView(label("⚠ Bu WebView profilleri ayıramadığı için çerez ve depolama TÜM tarayıcılardan silinir.", 13, th.dim), margins(-1, -2, 22, 4, 22, 4));
        LinearLayout b = line(); b.setPadding(dp(14), dp(10), dp(14), 0);
        b.addView(pill("İptal", th.card, th.text, v -> closeSheets()), lp(0, -2, 1));
        TextView go = pill("🔥 Yak", th.dark ? 0xFFF2F3F5 : 0xFF202124, th.dark ? 0xFF202124 : Color.WHITE, v -> {
            boolean any = false;
            for (CheckBox c : box) any |= c.isChecked();
            if (!any) { toast("Önce en az birini seç"); return; }
            closeSheets();
            burn(box[0].isChecked(), box[1].isChecked(), box[2].isChecked(), box[3].isChecked(), box[4].isChecked());
            toast("Seçilen veriler silindi");
        });
        LinearLayout.LayoutParams p = lp(0, -2, 1); p.setMargins(dp(12), 0, 0, 0);
        b.addView(go, p);
        l.addView(b);
        sheet("Hızlı Yakma", "Seçtiğin verileri hemen sil", l);
    }

    // ---------- Tema ----------
    private void setThemeValue(String value) {
        JSONObject b = store.browser(myId); Store.set(b, "theme", value); store.putBrowser(b); me = b;
        closeSheets(); saveTabs(); recreate();
    }
    private void showThemes() {
        GridLayout g = new GridLayout(this); g.setColumnCount(5); g.setPadding(dp(12), dp(14), dp(12), dp(20));
        int w = (getResources().getDisplayMetrics().widthPixels - dp(24)) / 5;
        String[] names = {"Varsayılan", "Işık", "Karanlık", "Şanslı", "Özel"};
        int[] marks = {R.drawable.i_phone, R.drawable.i_sun, R.drawable.i_moon, R.drawable.i_slot, R.drawable.i_bucket};
        String selected = me.optString("theme", "system");
        String[] values = {"system", "light", "dark"};
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            boolean on = i < 3 && values[i].equals(selected);
            g.addView(swatch(th.card, marks[i], names[i], on, v -> {
                if (n < 3) setThemeValue(values[n]);
                else if (n == 3) setThemeValue(String.format("#%06X", new Random().nextInt(0x1000000)));
                else customColor();
            }), new ViewGroup.LayoutParams(w, -2));
        }
        for (int c : Theme.PRESETS) {
            String hex = String.format("#%06X", c & 0xFFFFFF);
            g.addView(swatch(c, 0, hex, hex.equalsIgnoreCase(selected), v -> setThemeValue(hex)), new ViewGroup.LayoutParams(w, -2));
        }
        sheet("Tema Seç", me.optString("name"), g, iconButton(R.drawable.i_trash, "Temayı sıfırla", v -> setThemeValue("system")));
    }
    private void customColor() {
        EditText e = field("#RRGGBB", "#", PLAIN);
        LinearLayout l = column(); l.setPadding(0, dp(8), 0, 0);
        cardField(l, R.drawable.i_bucket, e);
        formSheet("Özel renk", "Örnek: #214F12", l, "Uygula", () -> {
            String s = e.getText().toString().trim();
            if (!s.matches("#[0-9a-fA-F]{6}")) { toast("Örnek: #214F12"); return false; }
            setThemeValue(s); return true;
        });
    }
    private View swatch(int color, int mark, String name, boolean selected, View.OnClickListener click) {
        LinearLayout l = column(); l.setGravity(Gravity.CENTER_HORIZONTAL); l.setPadding(0, 0, 0, dp(14));
        ImageView i = new ImageView(this);
        if (mark != 0) { i.setImageResource(mark); i.setImageTintList(ColorStateList.valueOf(th.text)); }
        else if (selected) { i.setImageResource(R.drawable.i_permission); i.setImageTintList(ColorStateList.valueOf(Color.luminance(color) < 0.35f ? Color.WHITE : Color.BLACK)); }
        i.setPadding(dp(15), dp(18), dp(15), dp(18));
        android.graphics.drawable.GradientDrawable bg = round(color, dp(20));
        bg.setStroke(dp(selected ? 2 : 1), selected ? th.text : th.line);
        i.setBackground(bg);
        l.addView(i, lp(dp(56), dp(62), 0));
        TextView n = label(name, 11, th.dim); n.setGravity(Gravity.CENTER); n.setPadding(0, dp(6), 0, 0);
        l.addView(n);
        l.setContentDescription(name);
        l.setOnClickListener(click);
        return l;
    }

    @Override void showPrivacy() {
        boolean on = store.flag("adblock", true);
        ask().setTitle("Reklam engelleme: " + (on ? "Açık" : "Kapalı"))
            .setMessage("Bu bir VPN değildir; IP adresini gizlemez. Bilinen reklam ve izleyicileri engeller, sponsorlu kutuları gizler.")
            .setPositiveButton(on ? "Kapat" : "Aç", (d, w) -> { store.setFlag("adblock", !on); reload(); })
            .setNegativeButton("Vazgeç", null).show();
    }

    // ---------- Hızlı arama ----------
    private void addDial(String title, String url) {
        JSONArray a = dial(); a.put(Store.obj("title", title, "url", url)); store.save("dial_" + myId, a);
    }
    @Override void showDialMenu() {
        EditText name = field("Ad", "", PLAIN), url = field("https://adres.com", "", PLAIN);
        ask().setTitle("Hızlı aramaya ekle").setMessage("Silmek için ana ekranda simgeye basılı tut.").setView(form(name, url))
            .setPositiveButton("Ekle", (d, w) -> {
                String n = name.getText().toString().trim(), u = url.getText().toString().trim();
                if (!u.isEmpty() && !u.contains("://")) u = "https://" + u;
                if (n.isEmpty() || !isWeb(u) || Uri.parse(u).getHost() == null) { toast("Ad ve geçerli adres yaz"); return; }
                addDial(n, u); if (!onPage()) showHome();
            }).setNegativeButton("Vazgeç", null).show();
    }

    // ---------- Yer imleri / geçmiş ----------
    private void addBookmark(Tab t) {
        String key = "bm_" + myId;
        JSONArray a = store.list(key);
        for (int i = 0; i < a.length(); i++) if (t.url.equals(a.optJSONObject(i).optString("url"))) { toast("Zaten yer imlerinde"); return; }
        a.put(Store.obj("url", t.url, "title", t.title, "time", System.currentTimeMillis()));
        store.save(key, a); toast("Yer imine eklendi");
    }
    private TextView empty(String s) {
        TextView t = label(s, 15, th.dim); t.setGravity(Gravity.CENTER); t.setPadding(dp(20), dp(80), dp(20), dp(100)); return t;
    }
    private void showLinks(String prefix, String heading) {
        String key = prefix + myId;
        LinearLayout l = column();
        EditText search = field("Ara…", "", PLAIN);
        LinearLayout list = column();
        l.addView(search, margins(-1, -2, 18, 6, 18, 4)); l.addView(list);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            JSONArray a = store.list(key);
            String q = search.getText().toString().toLowerCase(new Locale("tr"));
            for (int i = 0; i < a.length() && list.getChildCount() < 200; i++) {
                JSONObject o = a.optJSONObject(i); final int n = i;
                if (!q.isEmpty() && !(o.optString("title") + " " + o.optString("url")).toLowerCase(new Locale("tr")).contains(q)) continue;
                LinearLayout row = item(R.drawable.i_globe, o.optString("title"), o.optString("url"),
                    iconButton(R.drawable.i_close, "Sil", v -> { JSONArray cur = store.list(key); cur.remove(n); store.save(key, cur); fill[0].run(); }),
                    v -> { closeSheets(); open(o.optString("url")); });
                LinearLayout mid = (LinearLayout) row.getChildAt(1);
                for (int k = 0; k < mid.getChildCount(); k++) { TextView tv = (TextView) mid.getChildAt(k); tv.setSingleLine(true); tv.setEllipsize(android.text.TextUtils.TruncateAt.END); }
                list.addView(row);
            }
            if (list.getChildCount() == 0) list.addView(empty("Burada henüz bir şey yok"));
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { fill[0].run(); }
        });
        fill[0].run();
        sheet(heading, null, l);
    }

    // ---------- Çevrimdışı sayfalar ----------
    private void savePage(Tab t) {
        if (t.offline != null) { toast("Bu sayfa zaten çevrimdışı"); return; }
        File dir = new File(getFilesDir(), "offline");
        if (!dir.isDirectory() && !dir.mkdirs()) { toast("Kaydedilemedi"); return; }
        String path = new File(dir, myId + "_" + System.currentTimeMillis() + ".mht").getAbsolutePath(), url = t.url, title = t.title;
        boolean incognito = t.incognito;
        if (incognito) { toast("Gizli sekmedeki sayfa kaydedilmez"); return; }
        t.web.saveWebArchive(path, false, saved -> {
            if (saved == null) { toast("Sayfa kaydedilemedi"); return; }
            JSONArray a = store.list("off_" + myId);
            a.put(Store.obj("path", saved, "url", url, "title", title, "time", System.currentTimeMillis()));
            store.save("off_" + myId, a); toast("Sayfa kaydedildi");
        });
    }
    private void showOffline() {
        String key = "off_" + myId;
        JSONArray a = store.list(key);
        LinearLayout l = column(); l.setPadding(0, dp(6), 0, dp(20));
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject o = a.optJSONObject(i); final int n = i;
            File f = new File(o.optString("path"));
            l.addView(item(R.drawable.i_offline, o.optString("title"), DateFormat.format("dd.MM.yyyy HH:mm", o.optLong("time")) + " • " + Formatter.formatShortFileSize(this, f.length()),
                iconButton(R.drawable.i_trash, "Sil", v -> { f.delete(); JSONArray cur = store.list(key); cur.remove(n); store.save(key, cur); closeSheets(); showOffline(); }),
                v -> { closeSheets(); openOffline(o.optString("path"), o.optString("url"), o.optString("title")); }));
        }
        if (a.length() == 0) l.addView(empty("Kaydettiğin sayfalar burada görünür"));
        sheet("Çevrimdışı Sayfalar", null, l);
    }

    // ---------- İndirmeler ----------
    @Override void askDownload(Tab t, String url, String agent, String disposition, String mime, String referer) {
        if (!isWeb(url)) { toast("Bu indirme türü henüz desteklenmiyor"); return; }
        String name = URLUtil.guessFileName(url, disposition, mime);
        Runnable start = () -> {
            if (!storageAllowed()) return;
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            String c = cookies(t.incognito).getCookie(url);
            if (c != null) r.addRequestHeader("Cookie", c);
            if (agent != null) r.addRequestHeader("User-Agent", agent);
            if (referer != null) r.addRequestHeader("Referer", referer);
            if (mime != null) r.setMimeType(mime);
            r.setTitle(name);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            long id = ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
            if (!t.incognito) {
                JSONArray a = store.list("dl_" + myId);
                a.put(Store.obj("id", id, "name", name, "host", Uri.parse(url).getHost(), "time", System.currentTimeMillis()));
                store.save("dl_" + myId, a);
            }
            toast("İndirme başladı");
        };
        if (!store.flag("askdl", true) || t.url.length() > 0 && sitePref("download", String.valueOf(Uri.parse(t.url).getHost())).equals("allow")) start.run();
        else ask().setTitle("İndirilsin mi?").setMessage(name).setPositiveButton("İndir", (d, w) -> start.run()).setNegativeButton("Vazgeç", null).show();
    }
    private static String kind(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.matches(".*\\.(mp3|m4a|wav|ogg|flac|aac)$")) return "Ses";
        if (n.matches(".*\\.(jpg|jpeg|png|gif|webp|svg)$")) return "Resim";
        if (n.matches(".*\\.(mp4|mkv|webm|avi|mov|ts)$")) return "Video";
        if (n.endsWith(".apk")) return "Uygulama";
        return "Diğer";
    }
    private void showDownloads(String filter) {
        LinearLayout l = column(); l.setPadding(0, dp(8), 0, dp(20));
        LinearLayout chips = line(); chips.setPadding(dp(12), 0, dp(12), dp(6));
        for (String f : new String[]{"Tüm", "Ses", "Resim", "Video", "Uygulama", "Diğer"}) {
            TextView c = pill(f, th.card, f.equals(filter) ? Theme.ACCENT : th.text, v -> { closeSheets(); showDownloads(f); });
            chips.addView(c, margins(-2, -2, 4, 0, 4, 0));
        }
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.addView(chips); l.addView(hs);
        DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        String key = "dl_" + myId;
        JSONArray a = store.list(key); int shown = 0;
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject o = a.optJSONObject(i); final int n = i; long id = o.optLong("id");
            if (!filter.equals("Tüm") && !filter.equals(kind(o.optString("name")))) continue;
            String state = "Dosya bulunamadı";
            if (o.optBoolean("hls")) {
                state = o.has("error") ? o.optString("error") : o.has("size") ? Formatter.formatShortFileSize(this, o.optLong("size"))
                    : HlsDownload.ACTIVE.containsKey(id) ? HlsDownload.ACTIVE.get(id) : "Yarıda kaldı";
            } else try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
                if (c != null && c.moveToFirst()) {
                    int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    long total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    state = status == DownloadManager.STATUS_SUCCESSFUL ? Formatter.formatShortFileSize(this, Math.max(total, 0))
                        : status == DownloadManager.STATUS_FAILED ? "Başarısız" : status == DownloadManager.STATUS_PAUSED ? "Bekliyor" : "İndiriliyor…";
                }
            }
            shown++;
            l.addView(item(R.drawable.i_file, o.optString("name"), state + " • " + o.optString("host"),
                iconButton(R.drawable.i_trash, "Sil", v -> ask().setMessage("İndirilen dosya da silinsin mi?")
                    .setPositiveButton("Dosyayı sil", (d, w) -> {
                        if (HlsDownload.ACTIVE.containsKey(id)) { toast("İndirme bitince silebilirsin"); return; }
                        if (!o.optBoolean("hls")) dm.remove(id);
                        else if (!o.optString("uri").isEmpty()) getContentResolver().delete(Uri.parse(o.optString("uri")), null, null);
                        else if (o.has("size")) new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), o.optString("name")).delete();
                        JSONArray cur = store.list(key); cur.remove(n); store.save(key, cur); closeSheets(); showDownloads(filter); })
                    .setNegativeButton("Vazgeç", null).show()),
                v -> { if (o.optBoolean("hls")) openHls(o); else openDownload(dm, id); }));
        }
        if (shown == 0) l.addView(empty("İndirdiğin dosyalar burada görünür"));
        sheet("İndirilenler", null, l, iconButton(R.drawable.i_file, "Sistem indirmeleri", v -> {
            try { startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); } catch (ActivityNotFoundException e) { toast("Açılamadı"); }
        }));
    }
    private void openHls(JSONObject o) {
        if (o.optString("uri").isEmpty()) { toast(o.has("size") ? "Dosya İndirilenler klasöründe" : "Dosya hazır değil"); return; }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(o.optString("uri")), "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | SecurityException e) { toast("Bu dosyayı açacak uygulama yok"); }
    }
    private void openDownload(DownloadManager dm, long id) {
        Uri u = dm.getUriForDownloadedFile(id);
        if (u == null) { toast("Dosya hazır değil"); return; }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, dm.getMimeTypeForDownloadedFile(id)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | SecurityException e) {
            try { startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); } catch (ActivityNotFoundException x) { toast("Bu dosyayı açacak uygulama yok"); }
        }
    }

    // ---------- Sayfada bul ----------
    private void findInPage() {
        android.webkit.WebView w = tab().web;
        EditText e = field("Aranacak yazı", "", PLAIN);
        Pop p = ask().setTitle("Sayfada bul").setView(form(e)).setPositiveButton("Sonraki", null).setNegativeButton("Kapat", null)
            .atTop().onClose(w::clearMatches);
        p.show();
        final String[] last = {""};
        p.positive.setOnClickListener(v -> {
            String q = e.getText().toString();
            if (q.equals(last[0])) w.findNext(true); else { last[0] = q; w.findAllAsync(q); }
        });
    }
}
