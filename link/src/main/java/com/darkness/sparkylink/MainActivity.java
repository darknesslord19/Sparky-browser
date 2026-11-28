package com.darkness.sparkylink;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Link defteri: tek link veya kategorili liste ekle, TV'ye gönder, kumanda et. */
public class MainActivity extends Activity {
    private static final int INK = 0xFF18181B, DIM = 0xFF71717A, SOFT = 0xFFF4F4F5, LINE = 0xFFE4E4E7, ACCENT = 0xFF0AA9E8;
    private static final int REQ_FILE = 1, MAX_FILE = 3 * 1024 * 1024;
    private static final String[] TYPES = {"auto", "single", "list"};
    private static final String[] TYPE_NAMES = {"Otomatik", "Tek kanal", "Kategorili liste"};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor(), keys = Executors.newSingleThreadExecutor();
    private final Set<String> selected = new HashSet<>();
    private final List<JSONObject> notes = new ArrayList<>();
    private SharedPreferences prefs;
    private Tv tv;
    private LinearLayout body;
    private TextView connectionText, sendButton, addButton, notesTab, remoteTab, playingText;
    private View dot, actions;
    private boolean remote, sending, online;
    private Dialog open;
    private String fileCategory = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("notes", MODE_PRIVATE);
        tv = new Tv(getApplicationContext());
        load();
        build();
        render();
        if (state == null) shared(getIntent());
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); shared(intent); }
    /** Başka uygulamadan "Paylaş" ile gelen link. */
    private void shared(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        String text = i.getStringExtra(Intent.EXTRA_TEXT);
        if (text != null) addSheet(text.length() > 20000 ? text.substring(0, 20000) : text);
    }
    @Override protected void onStart() { super.onStart(); tv.recheck(); checkConnection(); }
    @Override protected void onStop() { tv.stopSearch(); super.onStop(); }
    @Override protected void onDestroy() {
        if (open != null) open.dismiss();
        sender.shutdown(); keys.shutdown();
        super.onDestroy();
    }

    // ---------- Kayıt ----------
    private void load() {
        notes.clear();
        try {
            JSONArray a = new JSONArray(prefs.getString("notes", "[]"));
            for (int i = 0; i < a.length(); i++) notes.add(a.getJSONObject(i));
        } catch (JSONException ignored) {}
    }
    private void save() { prefs.edit().putString("notes", new JSONArray(notes).toString()).apply(); }
    private File file(String id) { return new File(getFilesDir(), "note_" + id + ".m3u"); }
    private static String newId() { return UUID.randomUUID().toString().replace("-", "").substring(0, 20); }
    private static void put(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    // ---------- Görünüm ----------
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private static GradientDrawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }
    private GradientDrawable outline(int color, int stroke, int radius) {
        GradientDrawable d = round(color, dp(radius)); d.setStroke(dp(1), stroke); return d;
    }
    private TextView text(String s, float size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private TextView bold(String s, float size, int color) {
        TextView t = text(s, size, color); t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); return t;
    }
    private TextView pill(String s, int fill, int color, Runnable click) {
        TextView t = bold(s, 15, color); t.setGravity(Gravity.CENTER); t.setPadding(dp(18), dp(14), dp(18), dp(14));
        t.setBackground(round(fill, dp(24))); t.setOnClickListener(v -> click.run());
        return t;
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private static LinearLayout.LayoutParams size(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    private LinearLayout.LayoutParams spaced(int top) { LinearLayout.LayoutParams p = size(-1, -2, 0); p.topMargin = dp(top); return p; }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private void build() {
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        LinearLayout root = column(); root.setBackgroundColor(Color.WHITE);
        // Android 15 ekranı kenardan kenara çizer; sistem çubukları kadar boşluk bırakılır.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout head = column(); head.setPadding(dp(18), dp(14), dp(18), dp(6));
        head.addView(bold("Sparky Link", 23, INK));
        LinearLayout connection = row(); connection.setBackground(round(SOFT, dp(16))); connection.setPadding(dp(14), dp(12), dp(14), dp(12));
        dot = new View(this);
        connection.addView(dot, size(dp(10), dp(10), 0));
        connectionText = text("", 14, INK); connectionText.setPadding(dp(10), 0, 0, 0);
        connection.addView(connectionText, size(0, -2, 1));
        connection.setOnClickListener(v -> { if (tv.paired()) connectionMenu(); else connectSheet(); });
        head.addView(connection, spaced(10));
        root.addView(head);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        body = column(); body.setPadding(dp(14), dp(6), dp(14), dp(14));
        scroll.addView(body);
        root.addView(scroll, size(-1, 0, 1));
        LinearLayout bar = row(); bar.setPadding(dp(14), dp(6), dp(14), dp(8));
        sendButton = pill("➤ TV'ye gönder", ACCENT, Color.WHITE, this::send);
        bar.addView(sendButton, size(0, -2, 1));
        addButton = pill("+ Ekle", INK, Color.WHITE, () -> addSheet(""));
        LinearLayout.LayoutParams ap = size(-2, -2, 0); ap.leftMargin = dp(10);
        bar.addView(addButton, ap);
        actions = bar;
        root.addView(bar);
        View divider = new View(this); divider.setBackgroundColor(LINE);
        root.addView(divider, size(-1, dp(1), 0));
        LinearLayout nav = row();
        notesTab = tab("📝 Defterim", false); remoteTab = tab("🎮 Kumanda", true);
        nav.addView(notesTab, size(0, -2, 1)); nav.addView(remoteTab, size(0, -2, 1));
        root.addView(nav);
        setContentView(root);
    }
    private TextView tab(String name, boolean isRemote) {
        TextView t = bold(name, 14, DIM); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(14), 0, dp(16));
        t.setOnClickListener(v -> { remote = isRemote; render(); if (isRemote) press(null); });
        return t;
    }
    private void showConnection() {
        dot.setBackground(round(online ? 0xFF16A34A : 0xFFA1A1AA, dp(5)));
        connectionText.setText(!tv.paired() ? "TV bağlı değil. Bağlanmak için dokun" : tv.name() + (online ? " bağlı • aynı Wi‑Fi" : " • şu an ulaşılamıyor"));
    }
    private void checkConnection() {
        showConnection();
        if (!tv.paired()) return;
        keys.execute(() -> {
            boolean ok;
            try { tv.request("/status", "", 5000); ok = true; } catch (IOException e) { ok = false; }
            boolean result = ok;
            main.post(() -> { online = result; showConnection(); });
        });
    }
    private void render() {
        body.removeAllViews();
        notesTab.setTextColor(remote ? DIM : INK); remoteTab.setTextColor(remote ? INK : DIM);
        actions.setVisibility(remote ? View.GONE : View.VISIBLE);
        showConnection();
        if (remote) { renderRemote(); return; }
        if (notes.isEmpty()) {
            TextView empty = text("Defter boş.\n\n+ Ekle ile tek M3U8/video linki ya da kategorili M3U listesi ekle.", 15, DIM);
            empty.setGravity(Gravity.CENTER); empty.setPadding(dp(24), dp(60), dp(24), 0);
            body.addView(empty);
        }
        for (JSONObject n : notes) body.addView(card(n), spaced(8));
        updateSend();
    }
    private void updateSend() {
        selected.retainAll(ids());
        sendButton.setText(sending ? "Gönderiliyor…" : "➤ TV'ye gönder" + (selected.isEmpty() ? "" : " (" + selected.size() + ")"));
        sendButton.setEnabled(!sending && !selected.isEmpty());
        sendButton.setBackground(round(sendButton.isEnabled() ? ACCENT : 0xFFD4D4D8, dp(24)));
    }
    private Set<String> ids() {
        Set<String> out = new HashSet<>();
        for (JSONObject n : notes) out.add(n.optString("id"));
        return out;
    }
    private TextView tag(String s, int fill, int color) {
        TextView t = bold(s, 11, color); t.setPadding(dp(7), dp(1), dp(7), dp(2)); t.setBackground(outline(fill, LINE, 6));
        return t;
    }
    private View card(JSONObject n) {
        String id = n.optString("id");
        LinearLayout c = row(); c.setBackground(outline(Color.WHITE, LINE, 18)); c.setPadding(dp(6), dp(10), dp(2), dp(10));
        CheckBox box = new CheckBox(this); box.setButtonTintList(ColorStateList.valueOf(INK)); box.setChecked(selected.contains(id));
        box.setOnCheckedChangeListener((v, on) -> { if (on) selected.add(id); else selected.remove(id); updateSend(); });
        c.addView(box);
        LinearLayout t = column(); t.setPadding(dp(6), 0, 0, 0);
        TextView name = bold(n.optString("name"), 15, INK); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); t.addView(name);
        TextView url = text(n.optBoolean("file") ? "Telefondaki dosyadan" : n.optString("url"), 12, DIM);
        url.setSingleLine(true); url.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); t.addView(url);
        LinearLayout tags = row(); tags.setPadding(0, dp(5), 0, 0);
        int type = Math.max(0, Arrays.asList(TYPES).indexOf(n.optString("type")));
        tags.addView(tag(n.optBoolean("file") ? "M3U dosyası" : type > 0 ? TYPE_NAMES[type] : Lines.tag(n.optString("url")), Color.WHITE, INK));
        LinearLayout.LayoutParams tp = size(-2, -2, 0); tp.leftMargin = dp(5);
        if (!n.optString("category").isEmpty()) tags.addView(tag(n.optString("category"), SOFT, INK), tp);
        if (n.optBoolean("sent")) {
            LinearLayout.LayoutParams sp = size(-2, -2, 0); sp.leftMargin = dp(5);
            tags.addView(tag("✓ TV'de", 0xFFDCFCE7, 0xFF166534), sp);
        }
        t.addView(tags);
        if (!n.optString("error").isEmpty()) t.addView(text(n.optString("error"), 12, 0xFFB91C1C));
        c.addView(t, size(0, -2, 1));
        TextView more = bold("⋮", 20, DIM); more.setGravity(Gravity.CENTER); more.setContentDescription("Seçenekler");
        more.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(n.optString("name"))
            .setItems(new String[]{"Düzenle", "Sil"}, (d, i) -> {
                if (i == 0) editSheet(n);
                else new AlertDialog.Builder(this).setMessage("Defterden silinsin mi? TV'deki kopyası TV ayarlarından silinir.")
                    .setPositiveButton("Sil", (x, w) -> { notes.remove(n); file(id).delete(); save(); render(); })
                    .setNegativeButton("Vazgeç", null).show();
            }).show());
        c.addView(more, size(dp(40), dp(48), 0));
        c.setOnClickListener(v -> box.toggle());
        return c;
    }

    // ---------- Paneller ----------
    private Dialog sheet(String title, LinearLayout content) {
        if (open != null) open.dismiss();
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout l = column(); l.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable bg = round(Color.WHITE, 0);
        bg.setCornerRadii(new float[]{dp(26), dp(26), dp(26), dp(26), 0, 0, 0, 0});
        l.setBackground(bg);
        l.addView(bold(title, 19, INK));
        l.addView(content, spaced(10));
        ScrollView s = new ScrollView(this); s.addView(l);
        d.setContentView(s);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -2); w.setGravity(Gravity.BOTTOM);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.show();
        w.setLayout(-1, -2);
        open = d;
        return d;
    }
    private EditText field(String hint, String value) {
        EditText e = new EditText(this); e.setHint(hint); e.setText(value); e.setTextSize(15);
        e.setTextColor(INK); e.setHintTextColor(DIM); e.setBackground(round(SOFT, dp(14))); e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }
    private LinearLayout twoButtons(String left, Runnable onLeft, String right, Runnable onRight) {
        LinearLayout l = row();
        l.addView(pill(left, SOFT, INK, onLeft), size(0, -2, 1));
        LinearLayout.LayoutParams p = size(0, -2, 1); p.leftMargin = dp(10);
        l.addView(pill(right, INK, Color.WHITE, onRight), p);
        return l;
    }
    /** Tür seçimi; dönen dizinin ilk öğesi seçili sıradır. */
    private int[] typeChooser(LinearLayout parent, String current) {
        int[] chosen = {Math.max(0, Arrays.asList(TYPES).indexOf(current))};
        LinearLayout l = row();
        TextView[] chips = new TextView[3];
        Runnable paint = () -> {
            for (int i = 0; i < 3; i++) {
                chips[i].setBackground(outline(i == chosen[0] ? INK : Color.WHITE, i == chosen[0] ? INK : LINE, 18));
                chips[i].setTextColor(i == chosen[0] ? Color.WHITE : INK);
            }
        };
        for (int i = 0; i < 3; i++) {
            int n = i;
            chips[i] = bold(TYPE_NAMES[i], 12, INK); chips[i].setGravity(Gravity.CENTER); chips[i].setPadding(dp(4), dp(10), dp(4), dp(10));
            chips[i].setOnClickListener(v -> { chosen[0] = n; paint.run(); });
            LinearLayout.LayoutParams p = size(0, -2, i == 2 ? 1.4f : 1); if (i > 0) p.leftMargin = dp(6);
            l.addView(chips[i], p);
        }
        paint.run();
        parent.addView(l, spaced(9));
        return chosen;
    }
    private void addSheet(String initial) {
        LinearLayout l = column();
        EditText links = field("Her satıra bir link:\nKanal adı | https://…m3u8\nhttps://…liste.m3u", initial);
        links.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        links.setMinLines(4); links.setMaxLines(7); links.setGravity(Gravity.TOP);
        l.addView(links);
        TextView count = text("", 12, DIM); l.addView(count, spaced(6));
        Runnable recount = () -> {
            int n = Lines.parse(links.getText().toString()).size();
            count.setText(n == 0 ? "Henüz link yok" : n + " link bulundu");
        };
        links.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { recount.run(); }
            @Override public void afterTextChanged(Editable e) {}
        });
        recount.run();
        int[] type = typeChooser(l, "auto");
        l.addView(text("Otomatik: TV linki okuyup tek kanal mı, kategorili liste mi kendisi anlar.", 12, DIM), spaced(5));
        EditText category = field("Kategori (isteğe bağlı)", ""); l.addView(category, spaced(9));
        LinearLayout advanced = column(); advanced.setVisibility(View.GONE);
        EditText referer = field("Referer", ""), agent = field("User‑Agent", "");
        advanced.addView(referer, spaced(0)); advanced.addView(agent, spaced(9));
        TextView toggle = text("▸ Gelişmiş (gerekirse)", 14, DIM); toggle.setPadding(0, dp(6), 0, dp(6));
        toggle.setOnClickListener(v -> advanced.setVisibility(advanced.getVisibility() == View.GONE ? View.VISIBLE : View.GONE));
        l.addView(toggle, spaced(6)); l.addView(advanced);
        l.addView(pill("📄 Telefondan .m3u dosyası seç", SOFT, INK, () -> {
            fileCategory = category.getText().toString().trim();
            try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_FILE); }
            catch (ActivityNotFoundException e) { toast("Dosya seçici bulunamadı"); }
        }), spaced(8));
        Dialog[] d = new Dialog[1];
        l.addView(twoButtons("İptal", () -> d[0].dismiss(), "Kaydet", () -> {
            List<Lines.Link> found = Lines.parse(links.getText().toString());
            if (found.isEmpty()) { toast("En az bir link yaz"); return; }
            int at = 0;
            for (Lines.Link link : found) {
                JSONObject n = new JSONObject();
                put(n, "id", newId()); put(n, "name", link.name); put(n, "url", link.url); put(n, "type", TYPES[type[0]]);
                put(n, "category", category.getText().toString().trim()); put(n, "referer", referer.getText().toString().trim());
                put(n, "agent", agent.getText().toString().trim());
                notes.add(at++, n);
                selected.add(n.optString("id"));
            }
            save(); remote = false; render(); d[0].dismiss();
        }), spaced(10));
        d[0] = sheet("Not ekle", l);
    }
    private void editSheet(JSONObject n) {
        boolean isFile = n.optBoolean("file");
        LinearLayout l = column();
        EditText name = field("Ad", n.optString("name")); l.addView(name);
        EditText url = field("Link", n.optString("url")); if (!isFile) l.addView(url, spaced(9));
        int[] type = isFile ? new int[]{2} : typeChooser(l, n.optString("type"));
        EditText category = field("Kategori (isteğe bağlı)", n.optString("category")); l.addView(category, spaced(9));
        EditText referer = field("Referer", n.optString("referer")), agent = field("User‑Agent", n.optString("agent"));
        l.addView(referer, spaced(9)); l.addView(agent, spaced(9));
        Dialog[] d = new Dialog[1];
        l.addView(twoButtons("İptal", () -> d[0].dismiss(), "Kaydet", () -> {
            String link = url.getText().toString().trim();
            if (!isFile && !link.matches("(?i)(https?|rtsp)://\\S+")) { toast("Link http, https veya rtsp ile başlamalı"); return; }
            String title = name.getText().toString().trim();
            put(n, "name", title.isEmpty() ? "Kanal" : title); put(n, "url", isFile ? "" : link); put(n, "type", TYPES[type[0]]);
            put(n, "category", category.getText().toString().trim()); put(n, "referer", referer.getText().toString().trim());
            put(n, "agent", agent.getText().toString().trim()); put(n, "sent", false); n.remove("error");
            selected.add(n.optString("id"));
            save(); render(); d[0].dismiss();
        }), spaced(12));
        d[0] = sheet("Notu düzenle", l);
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQ_FILE || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) { out.write(b, 0, n); if (out.size() > MAX_FILE) { toast("Dosya çok büyük (en fazla 3 MB)"); return; } }
            String content = new String(out.toByteArray(), StandardCharsets.UTF_8);
            if (!content.contains("#EXTINF") && Lines.parse(content).isEmpty()) { toast("Bu dosyada kanal listesi yok"); return; }
            String id = newId(), name = "M3U listesi";
            try (android.database.Cursor c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0).replaceAll("(?i)\\.(m3u8?|txt)$", "");
            }
            try (OutputStream o = new FileOutputStream(file(id))) { o.write(content.getBytes(StandardCharsets.UTF_8)); }
            JSONObject note = new JSONObject();
            put(note, "id", id); put(note, "name", name); put(note, "url", ""); put(note, "type", "list"); put(note, "file", true);
            put(note, "category", fileCategory);
            notes.add(0, note); selected.add(id);
            save();
            if (open != null) open.dismiss();
            remote = false; render();
        } catch (IOException | RuntimeException e) { toast("Dosya okunamadı"); }
    }

    // ---------- TV bağlantısı ----------
    private void connectionMenu() {
        new AlertDialog.Builder(this).setTitle(tv.name())
            .setItems(new String[]{"Bağlantıyı yenile", "Başka TV ile eşleş", "TV'yi unut"}, (d, i) -> {
                if (i == 0) { tv.recheck(); checkConnection(); }
                else if (i == 1) connectSheet();
                else { tv.forget(); online = false; render(); }
            }).show();
    }
    private void connectSheet() {
        LinearLayout l = column();
        l.addView(text("TV'de Sparky TV açık olsun ve eşleştirme ekranında dursun.", 13, DIM));
        LinearLayout list = column(); l.addView(list, spaced(8));
        EditText address = field("Bulunmazsa TV'deki adres (192.168…)", "");
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText code = field("TV'deki 6 haneli kod", "");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        Tv.Found[] chosen = {null};
        Runnable fill = () -> {
            list.removeAllViews();
            List<Tv.Found> all;
            synchronized (tv.found) { all = new ArrayList<>(tv.found.values()); }
            if (all.isEmpty()) list.addView(text("🔎 TV aranıyor…", 14, INK));
            if (all.size() == 1 && chosen[0] == null) chosen[0] = all.get(0);
            for (Tv.Found f : all) {
                boolean on = chosen[0] != null && chosen[0].name.equals(f.name);
                if (on) chosen[0] = f;
                TextView t = bold("📺 " + f.name + "\n" + f.host, 14, INK);
                t.setPadding(dp(14), dp(10), dp(14), dp(10));
                GradientDrawable bg = round(Color.WHITE, dp(14)); bg.setStroke(dp(on ? 2 : 1), on ? ACCENT : LINE); t.setBackground(bg);
                t.setOnClickListener(v -> { chosen[0] = f; address.setText(""); for (int i = 0; i < list.getChildCount(); i++) list.getChildAt(i).setAlpha(list.getChildAt(i) == v ? 1f : 0.45f); });
                list.addView(t, spaced(6));
            }
        };
        l.addView(address, spaced(10)); l.addView(code, spaced(9));
        Dialog[] d = new Dialog[1];
        boolean[] busy = {false};
        l.addView(twoButtons("İptal", () -> d[0].dismiss(), "Eşleştir", () -> {
            if (busy[0]) return;
            Tv.Found target = address.getText().toString().trim().isEmpty() ? chosen[0] : Tv.manual(address.getText().toString());
            if (target == null) { toast(address.getText().length() > 0 ? "Adres geçersiz" : "Bir TV seç ya da adresini yaz"); return; }
            String entered = code.getText().toString().trim();
            if (entered.length() != 6) { toast("6 haneli kodu yaz"); return; }
            busy[0] = true;
            sender.execute(() -> {
                String error = null;
                try { tv.pair(target, entered); }
                catch (Tv.Problem e) { error = e.getMessage(); }
                catch (IOException e) { error = "TV'ye ulaşılamadı"; }
                String message = error;
                main.post(() -> {
                    busy[0] = false;
                    if (isDestroyed()) return;
                    if (message != null) { toast(message); return; }
                    online = true; d[0].dismiss(); render(); toast("TV bağlandı");
                });
            });
        }), spaced(12));
        d[0] = sheet("TV'ye bağlan", l);
        d[0].setOnDismissListener(x -> tv.stopSearch());
        tv.stopSearch();
        tv.search(fill);
        fill.run();
    }
    private void send() {
        if (!tv.paired()) { connectSheet(); return; }
        List<JSONObject> chosen = new ArrayList<>();
        for (JSONObject n : notes) if (selected.contains(n.optString("id"))) chosen.add(n);
        if (chosen.isEmpty() || sending) return;
        sending = true; updateSend();
        // Arka plan, ekrandaki notların değiştirilmeyen kopyalarıyla çalışır.
        List<String> copies = new ArrayList<>();
        for (JSONObject n : chosen) copies.add(n.toString());
        sender.execute(() -> {
            int channels = 0, failed = 0;
            String stop = null;
            for (int i = 0; i < copies.size() && stop == null; i++) {
                try {
                    JSONObject n = new JSONObject(copies.get(i));
                    String id = n.getString("id");
                    if (n.optBoolean("file")) n.put("content", read(file(id)));
                    n.remove("sent"); n.remove("error");
                    JSONObject result = new JSONObject(tv.request("/add", new JSONObject().put("sources", new JSONArray().put(n)).toString(), 90000))
                        .getJSONArray("results").getJSONObject(0);
                    boolean ok = result.optBoolean("ok");
                    String error = ok ? "" : result.optString("error", "Eklenemedi");
                    if (ok) channels += result.optInt("channels"); else failed++;
                    main.post(() -> mark(id, ok, error));
                } catch (Tv.Problem e) { stop = e.getMessage(); }
                catch (IOException | JSONException e) { stop = "Gönderilemedi"; }
            }
            String message = stop != null ? stop : channels + " kanal TV'ye eklendi" + (failed > 0 ? ", " + failed + " not eklenemedi" : "");
            boolean reached = stop == null;
            main.post(() -> {
                sending = false;
                if (isDestroyed()) return;
                online = reached; toast(message); render();
            });
        });
    }
    private void mark(String id, boolean ok, String error) {
        for (JSONObject n : notes) if (n.optString("id").equals(id)) {
            put(n, "sent", ok); put(n, "error", error);
            if (ok) selected.remove(id);
        }
        save();
        if (!isDestroyed() && !remote) render();
    }
    private static String read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // ---------- Kumanda ----------
    private TextView key(String name, String command, boolean main) {
        TextView t = bold(name, main ? 18 : 14, main ? INK : Color.WHITE);
        t.setGravity(Gravity.CENTER); t.setBackground(round(main ? Color.WHITE : 0xFF2D2F36, dp(main ? 40 : 16)));
        t.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); press(command); });
        return t;
    }
    private void renderRemote() {
        LinearLayout pad = column(); pad.setBackground(round(0xFF1C1D21, dp(34))); pad.setPadding(dp(14), dp(14), dp(14), dp(14));
        View[][] rows = {
            {new View(this), key("▲", "up", false), new View(this)},
            {key("◀", "left", false), key("OK", "ok", true), key("▶", "right", false)},
            {new View(this), key("▼", "down", false), new View(this)},
            {key("↩ Geri", "back", false), key("☰ Menü", "menu", false), key("★ Favori", "fav", false)},
            {key("Kanal +", "chup", false), key("⏯ Oynat", "play", false), key("Kanal −", "chdown", false)}};
        for (int r = 0; r < rows.length; r++) {
            LinearLayout line = row();
            for (View v : rows[r]) {
                LinearLayout.LayoutParams p = size(0, dp(r < 3 ? 66 : 52), 1); p.setMargins(dp(4), dp(r == 3 ? 14 : 4), dp(4), dp(4));
                line.addView(v, p);
            }
            pad.addView(line);
        }
        body.addView(pad, spaced(8));
        playingText = text(tv.paired() ? "" : "Önce TV'ye bağlan.", 14, DIM); playingText.setGravity(Gravity.CENTER);
        body.addView(playingText, spaced(12));
    }
    /** command null ise yalnızca TV'de oynayan kanal sorulur. */
    private void press(String command) {
        if (!tv.paired()) { if (command != null) connectSheet(); return; }
        keys.execute(() -> {
            String playing = null, error = null;
            try {
                if (command != null) tv.request("/key", command, 4000);
                if (command != null) Thread.sleep(150);
                playing = new JSONObject(tv.request("/status", "", 4000)).optString("playing");
            } catch (Tv.Problem e) { error = e.getMessage(); }
            catch (IOException | JSONException e) { error = "TV'ye ulaşılamadı"; }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            String name = playing, message = error;
            main.post(() -> {
                if (isDestroyed()) return;
                online = message == null; showConnection();
                if (remote && playingText != null) playingText.setText(message != null ? message : name == null || name.isEmpty() ? "TV'de: menü" : "TV'de: " + name);
            });
        });
    }
}
