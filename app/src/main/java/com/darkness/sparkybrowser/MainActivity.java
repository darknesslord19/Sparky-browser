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
import android.webkit.URLUtil;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;

/** Paneller: menü, sekmeler, Browser++, ayarlar, tema, veri silme ve listeler. */
public class MainActivity extends BrowserActivity {
    private static final int REQ_IMAGE = 10;
    private Consumer<String> imagePicked;
    private Dialog lockDialog;

    // ---------- Menü ----------
    @Override void showMenu() {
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

        body.addView(tiles(3,
            tile(R.drawable.i_browsers, "Browser++", () -> showBrowsers()),
            tile(R.drawable.i_incognito, "Gizli sekme", () -> addTab("", true)),
            tile(R.drawable.i_heart, "Varsayılan yap", this::makeDefault)));
        body.addView(divider());
        body.addView(tiles(2,
            wide(R.drawable.i_history, "Geçmiş", () -> showLinks("hist_", "Geçmiş")),
            wide(R.drawable.i_bookmark, "Yer imleri", () -> showLinks("bm_", "Yer imleri")),
            wide(R.drawable.i_download, "İndirilenler", () -> showDownloads("Tüm")),
            wide(R.drawable.i_offline, "Çevrimdışı", () -> showOffline())));
        if (onPage()) {
            body.addView(divider());
            Tab t = tab();
            body.addView(tiles(3,
                tile(R.drawable.i_star, "Yer imi ekle", () -> addBookmark(t)),
                tile(R.drawable.i_save, "Sayfayı kaydet", () -> savePage(t)),
                tile(R.drawable.i_share, "Paylaş", () -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t.url), "Paylaş"))),
                tile(R.drawable.i_find, "Sayfada bul", () -> findInPage()),
                tile(R.drawable.i_desktop, t.desktop ? "Mobil site" : "Masaüstü", () -> { t.desktop = !t.desktop; applyAgent(t.web, t.desktop); t.web.reload(); }),
                tile(R.drawable.i_plus, "Hızlı aramaya", () -> { addDial(t.title, t.url); toast("Hızlı aramaya eklendi"); })));
        }
        body.addView(divider());
        LinearLayout bar = line(); bar.setPadding(dp(8), dp(8), dp(8), dp(10));
        bar.addView(circle(R.drawable.i_settings, "Ayarlar", () -> showSettings()), lp(0, dp(52), 1));
        bar.addView(circle(R.drawable.i_fire, "Hızlı yakma", () -> showBurn()), lp(0, dp(52), 1));
        bar.addView(circle(R.drawable.i_palette, "Tema", () -> showThemes()), lp(0, dp(52), 1));
        View fw = circle(R.drawable.i_forward, "İleri", this::forward); fw.setAlpha(canForward() ? 1f : 0.35f);
        bar.addView(fw, lp(0, dp(52), 1));
        bar.addView(circle(R.drawable.i_reload, "Yenile", this::reload), lp(0, dp(52), 1));
        bar.addView(circle(R.drawable.i_power, "Kapat", this::finishAndRemoveTask), lp(0, dp(52), 1));
        body.addView(bar);
        sheet(null, null, body);
    }
    private void then(Runnable r) { closeSheets(); r.run(); }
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
        int count = store.list("tabs_" + id).length();
        TextView foot = label(active ? "● Aktif" : OPEN.containsKey(id) ? "Açık • geçmek için dokun" : count == 0 ? "Yeni Tarayıcı • açmak için dokun" : count + " sekme • açmak için dokun", 14, th.dim);
        foot.setGravity(Gravity.CENTER); foot.setPadding(dp(8), dp(13), dp(8), dp(13));
        card.addView(foot);
        // Parolalı tarayıcı kendi kilit ekranını gösterir.
        card.setOnClickListener(v -> { if (!active) { closeSheets(); launch(id); } });
        card.setLayoutParams(margins(-1, -2, 0, 0, 0, 12));
        return card;
    }
    private void launch(String id) { saveTabs(); startActivity(Router.intentFor(this, id, null)); }

    /** Ad + ikon seçtirir; kaydedince ana ekrana simge eklemeyi önerir. */
    private void createBrowser() {
        JSONObject draft = Store.newBrowser(Store.newId(), "", Avatar.EMOJI[1], Avatar.COLORS[0]);
        EditText name = field("Tarayıcı adı", "", PLAIN);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        pickAvatar(draft, name, "Yeni Tarayıcı", () -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) { toast("Geçerli bir ad yaz"); return false; }
            Store.set(draft, "name", n);
            store.putBrowser(draft);
            showBrowsers();
            ask().setTitle(n + " hazır").setMessage("Telefon ekranına kendi adı ve ikonuyla simge eklensin mi?")
                .setPositiveButton("Ana ekrana ekle", (d, w) -> pin(draft))
                .setNegativeButton("Sonra", null).show();
            return true;
        });
    }
    private interface Save { boolean run(); }
    private void pickAvatar(JSONObject draft, EditText name, String title, Save save) {
        LinearLayout l = column(); l.setPadding(dp(18), dp(10), dp(18), dp(18));
        ImageView preview = new ImageView(this);
        Runnable refresh = () -> preview.setImageBitmap(Avatar.rounded(this, draft, dp(84)));
        refresh.run();
        LinearLayout center = line(); center.setGravity(Gravity.CENTER); center.addView(preview, lp(dp(84), dp(84), 0));
        l.addView(center);
        if (name != null) l.addView(name, margins(-1, -2, 0, 10, 0, 6));
        GridLayout g = new GridLayout(this); g.setColumnCount(6);
        int w = (getResources().getDisplayMetrics().widthPixels - dp(36)) / 6;
        for (String e : Avatar.EMOJI) {
            TextView t = label(e, 24, th.text); t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> { Store.set(draft, "avatar", e); draft.remove("image"); refresh.run(); });
            g.addView(t, new ViewGroup.LayoutParams(w, dp(48)));
        }
        l.addView(g);
        LinearLayout colors = line();
        for (int c : Avatar.COLORS) {
            View dot = new View(this); dot.setBackground(round(c, dp(17))); dot.setContentDescription("İkon rengi");
            dot.setOnClickListener(v -> { Store.set(draft, "color", c); draft.remove("image"); refresh.run(); });
            FrameLayout f = new FrameLayout(this); f.addView(dot, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));
            colors.addView(f, lp(0, dp(48), 1));
        }
        l.addView(colors);
        l.addView(pill("🖼  Galeriden resim seç", th.card, th.text, v -> chooseImage(file -> { Store.set(draft, "image", file); refresh.run(); })), margins(-1, -2, 0, 8, 0, 10));
        l.addView(pill("Kaydet", Theme.ACCENT, Color.WHITE, v -> {
            Dialog d = (Dialog) v.getTag();
            if (save.run()) d.dismiss();
        }));
        View saveButton = l.getChildAt(l.getChildCount() - 1);
        saveButton.setTag(sheet(title, null, l));
    }
    private void chooseImage(Consumer<String> done) {
        imagePicked = done; picking = true;
        try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_IMAGE); }
        catch (ActivityNotFoundException e) { picking = false; toast("Resim seçici bulunamadı"); }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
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
            pickAvatar(draft, null, "Avatarı değiştir", () -> { store.putBrowser(draft); changed(draft); showBrowsers(); return true; });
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
        ask().setTitle("Yeniden adlandır").setView(form(e)).setPositiveButton("Kaydet", (d, w) -> {
            String n = e.getText().toString().trim();
            if (n.isEmpty()) { toast("Geçerli bir ad yaz"); return; }
            JSONObject x = store.browser(id); Store.set(x, "name", n); store.putBrowser(x); changed(x); showBrowsers();
        }).setNegativeButton("Vazgeç", null).show();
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
        ask().setTitle("Parola").setView(form(a, c, hint)).setPositiveButton("Kaydet", (d, w) -> {
            String p = a.getText().toString();
            if (p.length() < 4 || !p.equals(c.getText().toString())) { toast("Parolalar kısa veya aynı değil"); return; }
            JSONObject b = store.browser(id);
            Store.setPass(b, p, hint.getText().toString().trim()); store.putBrowser(b); changed(b); toast("Parola kaydedildi");
        }).setNegativeButton("Vazgeç", null).show();
    }
    private void guard(JSONObject b, Runnable ok) {
        if (!b.has("pass")) { ok.run(); return; }
        EditText e = field("Parola", "", SECRET);
        String hint = b.optString("hint");
        ask().setTitle("🔒 " + b.optString("name")).setMessage(hint.isEmpty() ? null : "İpucu: " + hint).setView(form(e))
            .setPositiveButton("Aç", (d, w) -> { if (Store.checkPass(b, e.getText().toString())) ok.run(); else toast("Yanlış parola"); })
            .setNegativeButton("Vazgeç", null).show();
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
        toggle(s, "adblock", true, "Reklam engelleme", "Bilinen reklam ve izleyici adreslerini engelle (temel liste)");
        s = section(l, R.drawable.i_search, "Arama motoru");
        s.addView(item(0, "Arama motoru", engineName(), null, v -> ask().setTitle("Arama motoru").setItems(ENGINES, (d, i) -> {
            store.setText("engine", ENGINE_URLS[i]); closeSheets(); toast(ENGINES[i] + " seçildi"); refreshEngine();
        }).show()));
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
        toggle(s, "popups", false, "Açılır pencereleri engelle", "Sitelerin yeni pencere açmasını tamamen engelle");
        toggle(s, "mute", false, "Sesi kapat", "Tüm siteleri sessize al (destekleyen WebView'lerde)");
        toggle(s, "external", true, "Dış uygulamaları aç", "Sitelerin sana sorarak uygulama açmasına izin ver");
        toggle(s, "zoomalways", false, "Her sayfada yakınlaştır", "Yakınlaştırma kısıtlamalarını aşmayı dene");
        s = section(l, R.drawable.i_download, "İndirme ayarları");
        toggle(s, "askdl", true, "İndirmeden önce sor", "Her indirmede onay iste");
        s = section(l, R.drawable.i_settings, "Diğerleri");
        s.addView(item(0, "Varsayılan tarayıcı yap", null, null, v -> makeDefault()));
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
        String[] marks = {"📱", "☀️", "🌙", "🎲", "🎨"};
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            g.addView(swatch(th.card, marks[i], names[i], v -> {
                if (n < 3) setThemeValue(new String[]{"system", "light", "dark"}[n]);
                else if (n == 3) setThemeValue(String.format("#%06X", new Random().nextInt(0x1000000)));
                else {
                    EditText e = field("#RRGGBB", "#", PLAIN);
                    ask().setTitle("Özel renk").setView(form(e)).setPositiveButton("Uygula", (d, x) -> {
                        String s = e.getText().toString().trim();
                        if (s.matches("#[0-9a-fA-F]{6}")) setThemeValue(s); else toast("Örnek: #214F12");
                    }).setNegativeButton("Vazgeç", null).show();
                }
            }), new ViewGroup.LayoutParams(w, -2));
        }
        for (int c : Theme.PRESETS) {
            String hex = String.format("#%06X", c & 0xFFFFFF);
            g.addView(swatch(c, "", hex, v -> setThemeValue(hex)), new ViewGroup.LayoutParams(w, -2));
        }
        sheet("Tema Seç", me.optString("name"), g);
    }
    private View swatch(int color, String mark, String name, View.OnClickListener click) {
        LinearLayout l = column(); l.setGravity(Gravity.CENTER_HORIZONTAL); l.setPadding(0, 0, 0, dp(14));
        TextView t = label(mark, 22, th.text); t.setGravity(Gravity.CENTER); t.setBackground(round(color, dp(20)));
        l.addView(t, lp(dp(56), dp(62), 0));
        TextView n = label(name, 11, th.dim); n.setGravity(Gravity.CENTER); n.setPadding(0, dp(6), 0, 0);
        l.addView(n);
        l.setOnClickListener(click);
        return l;
    }

    @Override void showPrivacy() {
        boolean on = store.flag("adblock", true);
        ask().setTitle("Reklam engelleme: " + (on ? "Açık" : "Kapalı"))
            .setMessage("Bu bir VPN değildir; IP adresini gizlemez. Yalnızca bilinen reklam ve izleyici adreslerini engeller.")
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
    @Override void askDownload(Tab t, String url, String agent, String disposition, String mime) {
        if (!isWeb(url)) { toast("Bu indirme türü henüz desteklenmiyor"); return; }
        String name = URLUtil.guessFileName(url, disposition, mime);
        Runnable start = () -> {
            if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
                toast("İzin verdikten sonra yeniden indir"); return;
            }
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            String c = cookies(t.incognito).getCookie(url);
            if (c != null) r.addRequestHeader("Cookie", c);
            if (agent != null) r.addRequestHeader("User-Agent", agent);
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
        if (!store.flag("askdl", true)) start.run();
        else ask().setTitle("İndirilsin mi?").setMessage(name).setPositiveButton("İndir", (d, w) -> start.run()).setNegativeButton("Vazgeç", null).show();
    }
    private static String kind(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.matches(".*\\.(mp3|m4a|wav|ogg|flac|aac)$")) return "Ses";
        if (n.matches(".*\\.(jpg|jpeg|png|gif|webp|svg)$")) return "Resim";
        if (n.matches(".*\\.(mp4|mkv|webm|avi|mov)$")) return "Video";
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
            try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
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
                    .setPositiveButton("Dosyayı sil", (d, w) -> { dm.remove(id); JSONArray cur = store.list(key); cur.remove(n); store.save(key, cur); closeSheets(); showDownloads(filter); })
                    .setNegativeButton("Vazgeç", null).show()),
                v -> openDownload(dm, id)));
        }
        if (shown == 0) l.addView(empty("İndirdiğin dosyalar burada görünür"));
        sheet("İndirilenler", null, l, iconButton(R.drawable.i_file, "Sistem indirmeleri", v -> {
            try { startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); } catch (ActivityNotFoundException e) { toast("Açılamadı"); }
        }));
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
        android.app.AlertDialog d = ask().setTitle("Sayfada bul").setView(form(e)).setPositiveButton("Sonraki", null).setNegativeButton("Kapat", null).create();
        d.setOnDismissListener(x -> w.clearMatches());
        d.show();
        final String[] last = {""};
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String q = e.getText().toString();
            if (q.equals(last[0])) w.findNext(true); else { last[0] = q; w.findAllAsync(q); }
        });
        d.getWindow().setGravity(Gravity.TOP);
    }
}
