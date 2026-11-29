package com.darkness.sparkybrowser;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * "Link listem": kaydedilen yayın linkleri, kategorileri, TMDB afişleri ve Sparky TV'ye aktarma.
 * Her tarayıcının listesi ayrıdır. TV'ye yalnızca ad, link, tür, kategori ve varsa afiş bilgisi gönderilir.
 */
final class LinkList {
    private static final String[] TYPES = {"auto", "single", "list"};
    private static final String[] TYPE_NAMES = {"Otomatik", "Tek kanal", "Kategorili liste"};
    private static final int LIMIT = 500;

    private final MainActivity a;
    private final Tv tv;
    private final TvRemote remote;
    private final Tmdb tmdb;
    private final ExecutorService posters = Executors.newSingleThreadExecutor();
    /** Bu oturumda sırada olan ve ulaşılamadığı için sonraya bırakılan aramalar. */
    private final Set<String> searching = new HashSet<>(), unreachable = new HashSet<>();
    private boolean badKey;
    private TextView tmdbButton;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private final Set<String> selected = new HashSet<>();
    /** null: tümü, "": kategorisizler. */
    private String filter;
    private boolean sending;
    private String progress = "";

    private Dialog screen;
    private LinearLayout body;
    private TextView countText, allButton, sendButton;

    LinkList(MainActivity activity) { a = activity; tv = new Tv(activity); remote = new TvRemote(activity, tv); tmdb = new Tmdb(activity); }
    void close() { tv.stopSearch(); background.shutdown(); posters.shutdownNow(); remote.close(); }

    // ---------- Depolama ----------
    private JSONArray items() { return a.store.list("links_" + a.myId); }
    private void save(JSONArray all) { if (a.store.browser(a.myId) != null) a.store.save("links_" + a.myId, all); }
    int count() { return items().length(); }
    private static JSONObject find(JSONArray all, String key, String value) {
        for (int i = 0; i < all.length(); i++) if (value.equals(all.optJSONObject(i).optString(key))) return all.optJSONObject(i);
        return null;
    }
    private List<String> categories() {
        String key = "cats_" + a.myId;
        if (!a.store.has(key)) return new ArrayList<>(Arrays.asList(LinkBook.DEFAULTS));
        JSONArray saved = a.store.list(key);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < saved.length(); i++) out.add(saved.optString(i));
        return out;
    }
    private void saveCategories(List<String> c) { a.store.save("cats_" + a.myId, new JSONArray(c)); }
    private String filmName(JSONArray all) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) names.add(all.optJSONObject(i).optString("name"));
        int next = LinkBook.nextFilm(Integer.parseInt(a.store.text("film_" + a.myId, "0")), names);
        a.store.setText("film_" + a.myId, String.valueOf(next));
        return "Film " + next;
    }
    /** Yeni kayıt listenin başına eklenir. */
    private boolean add(String name, String url, String type, String category, String format) {
        JSONArray all = items();
        if (all.length() >= LIMIT) { a.toast("Liste dolu (" + LIMIT + " link). Önce bazılarını sil."); return false; }
        if (name.isEmpty()) name = filmName(all);
        JSONArray out = new JSONArray().put(Store.obj("id", Store.newId(), "name", name, "url", url, "type", type,
            "category", category, "format", format, "time", System.currentTimeMillis(), "tv", false));
        for (int i = 0; i < all.length(); i++) out.put(all.opt(i));
        save(out);
        lookup();
        return true;
    }

    // ---------- Sniffer düğmesi ----------
    View button(BrowserActivity.Tab t, BrowserActivity.Media m, String suffix) {
        ImageView i = a.iconButton(R.drawable.i_link, "Link listeme ekle", null);
        if (find(items(), "url", m.url) != null) mark(i);
        else i.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(10));
        i.setOnClickListener(v -> {
            if (t.incognito) { a.toast("Gizli sekmedeki linkler kaydedilmez"); return; }
            if (find(items(), "url", m.url) != null) { snack(v, "Zaten listede"); return; }
            if (!LinkBook.validUrl(m.url)) { a.toast("Bu link listeye eklenemiyor"); return; }
            String title = t.title == null || t.title.equals("Ev") || t.title.startsWith("http") ? "" : LinkBook.cut(t.title, 80 - suffix.length());
            if (!add(title.isEmpty() ? "" : title + suffix, m.url, "auto", "", m.type)) return;
            mark(i);
            snack(v, "Listeye eklendi");
        });
        return i;
    }
    private void mark(ImageView i) {
        i.setImageResource(R.drawable.i_check);
        i.setImageTintList(ColorStateList.valueOf(a.th.bg));
        // 38×44 dp'lik yuvada 34 dp'lik daire.
        i.setBackground(new android.graphics.drawable.InsetDrawable(a.round(a.th.text, a.dp(17)), a.dp(2), a.dp(5), a.dp(2), a.dp(5)));
        i.setPadding(a.dp(9), a.dp(12), a.dp(9), a.dp(12));
    }
    /** Panelin altında "Listeyi aç" düğmeli kısa bildirim. */
    private PopupWindow shown;
    private void snack(View anchor, String text) {
        View window = anchor.getRootView();
        if (shown != null) shown.dismiss();
        LinearLayout row = a.line();
        row.setBackground(a.round(a.th.text, a.dp(16))); row.setPadding(a.dp(16), a.dp(6), a.dp(8), a.dp(6));
        TextView message = a.label(text, 15, a.th.bg); message.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        row.addView(message, BaseActivity.lp(0, -2, 1));
        PopupWindow popup = new PopupWindow(row, a.getResources().getDisplayMetrics().widthPixels - a.dp(28), -2);
        row.addView(a.pill("Listeyi aç", a.th.bg, a.th.text, v -> { popup.dismiss(); a.closeSheets(); show(); }), BaseActivity.lp(-2, -2, 0));
        shown = popup;
        View.OnAttachStateChangeListener gone = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { popup.dismiss(); }
        };
        window.addOnAttachStateChangeListener(gone);
        popup.setOnDismissListener(() -> window.removeOnAttachStateChangeListener(gone));
        popup.showAtLocation(window, Gravity.BOTTOM, 0, a.dp(18));
        main.postDelayed(() -> { if (popup.isShowing()) popup.dismiss(); }, 3200);
    }

    // ---------- Liste ekranı ----------
    void show() {
        selected.clear(); filter = null;
        unreachable.clear();
        LinearLayout head = a.column();
        LinearLayout top = a.line(); top.setPadding(a.dp(8), a.dp(14), a.dp(12), a.dp(12));
        top.addView(a.iconButton(R.drawable.i_back, "Geri", v -> { a.closeSheets(); a.showMenu(true); }), BaseActivity.lp(a.dp(44), a.dp(44), 0));
        LinearLayout names = a.column(); names.setPadding(a.dp(6), 0, 0, 0);
        TextView heading = a.bold("Link listem", 20); heading.setSingleLine(true); heading.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(heading);
        countText = a.label("", 13, a.th.dim); names.addView(countText);
        top.addView(names, BaseActivity.lp(0, -2, 1));
        tmdbButton = a.pill("", 0, a.th.text, v -> keySheet());
        tmdbButton.setBackground(outline(a.dp(18))); tmdbButton.setTextSize(12); tmdbButton.setSingleLine(true);
        tmdbButton.setPadding(a.dp(11), a.dp(7), a.dp(11), a.dp(7)); tmdbButton.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        top.addView(tmdbButton);
        allButton = a.bold("Tümü", 15); allButton.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
        allButton.setOnClickListener(v -> {
            List<JSONObject> part = visible();
            boolean every = allSelected(part);
            for (JSONObject o : part) { if (every) selected.remove(o.optString("id")); else selected.add(o.optString("id")); }
            render();
        });
        top.addView(allButton);
        head.addView(top); head.addView(a.divider());

        body = a.column(); body.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(6));

        LinearLayout foot = a.column();
        foot.addView(a.divider());
        LinearLayout buttons = a.line(); buttons.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(14));
        buttons.addView(footButton("+ Ekle", false, v -> edit(null)), BaseActivity.lp(0, a.dp(50), 1));
        ImageView trash = a.iconButton(R.drawable.i_trash, "Seçilenleri sil", v -> deleteSelected());
        trash.setBackground(outline(a.dp(16))); trash.setPadding(a.dp(13), a.dp(13), a.dp(13), a.dp(13));
        buttons.addView(trash, a.margins(a.dp(50), a.dp(50), 8, 0, 8, 0));
        sendButton = footButton("", true, v -> send());
        buttons.addView(sendButton, BaseActivity.lp(0, a.dp(50), 2.3f));
        foot.addView(buttons);

        screen = a.panel(head, body, foot, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.9f));
        render();
        lookup();
    }
    private GradientDrawable outline(int radius) {
        GradientDrawable g = a.round(Color.TRANSPARENT, radius); g.setStroke(a.dp(1), a.th.dim); return g;
    }
    private TextView footButton(String text, boolean primary, View.OnClickListener click) {
        TextView t = a.pill(text, 0, primary ? a.th.bg : a.th.text, click);
        t.setBackground(primary ? a.round(a.th.text, a.dp(16)) : outline(a.dp(16)));
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setPadding(a.dp(6), 0, a.dp(6), 0); t.setMaxLines(2); t.setTextSize(14);
        return t;
    }
    /** Süzgece uyan kayıtlar, kategori sırasına göre. */
    private List<JSONObject> visible() {
        JSONArray all = items();
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (filter == null || filter.equals(o.optString("category"))) out.add(o);
        }
        List<String> c = categories();
        Collections.sort(out, Comparator.comparingInt((JSONObject o) -> LinkBook.order(c, o.optString("category"))));
        return out;
    }
    private boolean allSelected(List<JSONObject> part) {
        if (part.isEmpty()) return false;
        for (JSONObject o : part) if (!selected.contains(o.optString("id"))) return false;
        return true;
    }
    private int chipScroll;
    private void render() {
        if (screen == null || !screen.isShowing()) return;
        JSONArray all = items();
        Set<String> present = new HashSet<>();
        Map<String, Integer> totals = new HashMap<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            present.add(o.optString("id"));
            totals.merge(o.optString("category"), 1, Integer::sum);
        }
        selected.retainAll(present);
        if (filter != null && !totals.containsKey(filter)) filter = null;

        body.removeAllViews();
        countText.setText(all.length() + " link");
        tmdbButton.setText(tmdb.ready() && !badKey ? "TMDB ✓" : "TMDB ayarla");

        LinearLayout connection = a.line();
        connection.setBackground(a.round(a.th.card, a.dp(14))); connection.setPadding(a.dp(13), a.dp(12), a.dp(13), a.dp(12));
        View led = new View(a); led.setBackground(a.round(tv.paired() ? 0xFF22C55E : 0xFF8A8D96, a.dp(5)));
        connection.addView(led, a.margins(a.dp(9), a.dp(9), 0, 0, 10, 0));
        connection.addView(a.label(tv.paired() ? tv.name() + " eşleşti\nAynı Wi‑Fi'de olun" : "Sparky TV bağlı değil. Bağlanmak için dokun", 13, a.th.text),
            BaseActivity.lp(0, -2, 1));
        if (tv.paired()) {
            LinearLayout open = a.line(); open.setBackground(a.round(a.th.text, a.dp(18)));
            open.setPadding(a.dp(12), a.dp(8), a.dp(14), a.dp(8));
            open.addView(a.icon(R.drawable.rc_remote, a.th.bg), a.margins(a.dp(20), a.dp(20), 0, 0, 6, 0));
            TextView word = a.label("Kumanda", 13, a.th.bg); word.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            open.addView(word);
            open.setContentDescription("TV kumandası");
            open.setOnClickListener(v -> remote.show());
            connection.addView(open, a.margins(-2, -2, 8, 0, 0, 0));
        }
        connection.setOnClickListener(v -> {
            if (!tv.paired()) pairing();
            else if (!sending) a.ask().setTitle(tv.name()).setMessage("Bu TV ile eşleşme kaldırılsın mı? Aktarmak için yeniden kod girmen gerekir.")
                .setPositiveButton("Bağlantıyı kaldır", (d, w) -> { tv.forget(); render(); }).setNegativeButton("Kapat", null).show();
        });
        body.addView(connection, a.margins(-1, -2, 0, 0, 0, 9));

        LinearLayout copies = a.line();
        TextView save = footButton("Yedekle", false, v -> askBackup());
        TextView load = footButton("Geri yükle", false, v -> { if (sending) a.toast("Aktarma bitince yeniden dene"); else a.chooseBackup(); });
        save.setAlpha(all.length() == 0 ? 0.35f : 1f); save.setEnabled(all.length() > 0);
        copies.addView(save, BaseActivity.lp(0, a.dp(40), 1));
        copies.addView(load, a.margins(0, a.dp(40), 9, 0, 0, 0));
        ((LinearLayout.LayoutParams) load.getLayoutParams()).weight = 1;
        body.addView(copies, a.margins(-1, -2, 0, 0, 0, 12));

        List<JSONObject> shownItems = visible();
        allButton.setVisibility(all.length() == 0 ? View.GONE : View.VISIBLE);
        allButton.setText(allSelected(shownItems) ? "Hiçbiri" : "Tümü");

        if (all.length() == 0) {
            TextView none = a.label("Liste boş.\n\nSniffer'da bağlantı simgesine bas ya da + Ekle ile elle gir.", 15, a.th.dim);
            none.setGravity(Gravity.CENTER); none.setPadding(a.dp(20), a.dp(60), a.dp(20), a.dp(60));
            body.addView(none);
        } else {
            LinearLayout chips = a.line();
            chip(chips, null, "Tümü");
            List<String> used = categories(); used.add("");
            for (String c : used) if (totals.containsKey(c)) chip(chips, c, (c.isEmpty() ? "Kategorisiz" : c) + " " + totals.get(c));
            HorizontalScrollView scroll = new HorizontalScrollView(a); scroll.setHorizontalScrollBarEnabled(false); scroll.addView(chips);
            scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> chipScroll = x);
            scroll.post(() -> scroll.scrollTo(chipScroll, 0));
            body.addView(scroll, a.margins(-1, -2, 0, 0, 0, 12));
            for (JSONObject o : shownItems) body.addView(card(o), a.margins(-1, -2, 0, 0, 0, 12));
        }
        int n = selected.size();
        sendButton.setText(sending ? "Aktarılıyor… " + progress : "Sparky TV'ye aktar" + (n > 0 ? " (" + n + ")" : ""));
        sendButton.setEnabled(!sending && n > 0);
        sendButton.setAlpha(sending || n > 0 ? 1f : 0.35f);
    }
    private void chip(LinearLayout row, String value, String text) {
        boolean on = Objects.equals(filter, value);
        TextView t = a.pill(text, 0, on ? a.th.bg : a.th.text, v -> { filter = value; render(); });
        t.setBackground(on ? a.round(a.th.text, a.dp(18)) : outline(a.dp(18)));
        t.setTextSize(13); t.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8)); t.setSingleLine(true);
        row.addView(t, a.margins(-2, -2, 0, 0, 7, 0));
    }
    private TextView tag(String text, boolean filled) {
        TextView t = a.oneLine(text, 12, a.th.text); t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        GradientDrawable g = a.round(filled ? a.th.line : Color.TRANSPARENT, a.dp(7));
        if (!filled) g.setStroke(a.dp(1), a.th.dim);
        t.setBackground(g); t.setPadding(a.dp(7), a.dp(2), a.dp(7), a.dp(2));
        return t;
    }
    private View card(JSONObject o) {
        String id = o.optString("id"), url = o.optString("url"), category = o.optString("category");
        LinearLayout card = a.line(); card.setGravity(Gravity.TOP);
        card.setBackground(a.round(a.th.card, a.dp(22))); card.setPadding(a.dp(6), a.dp(8), a.dp(6), a.dp(2));
        CheckBox box = new CheckBox(a); box.setButtonTintList(ColorStateList.valueOf(a.th.text));
        box.setContentDescription(o.optString("name") + " seç");
        box.setChecked(selected.contains(id));
        box.setOnCheckedChangeListener((v, on) -> { if (on) selected.add(id); else selected.remove(id); render(); });
        card.addView(box, BaseActivity.lp(-2, -2, 0));
        JSONObject art = artOf(o);
        String shownName = art == null ? o.optString("name") : art.optString("title");
        FrameLayout poster = new FrameLayout(a);
        poster.setBackground(a.round(a.th.line, a.dp(9))); poster.setClipToOutline(true);
        TextView letters = a.bold(LinkBook.cut(shownName, 2).toUpperCase(new Locale("tr")), 18); letters.setGravity(Gravity.CENTER);
        poster.addView(letters, new FrameLayout.LayoutParams(-1, -1));
        ImageView picture = new ImageView(a); picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setContentDescription(shownName + " afişi");
        poster.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        if (art != null) Tmdb.show(art.optString("poster"), picture, () -> letters.setVisibility(View.INVISIBLE));
        if (wantsArt(o) && tmdb.ready()) poster.setOnClickListener(v -> pickPoster(id));
        card.addView(poster, a.margins(a.dp(58), a.dp(87), 2, 6, 4, 0));

        LinearLayout mid = a.column(); mid.setPadding(a.dp(6), a.dp(5), a.dp(4), 0);
        LinearLayout title = a.line();
        TextView name = a.oneLine(shownName, 16, a.th.text); name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        // Uzun adda kalem simgesi görünür kalsın.
        name.setMaxWidth(a.getResources().getDisplayMetrics().widthPixels - a.dp(194));
        title.addView(name, BaseActivity.lp(-2, -2, 0));
        title.addView(a.icon(R.drawable.i_edit, a.th.dim), a.margins(a.dp(15), a.dp(15), 6, 0, 0, 0));
        title.setOnClickListener(v -> edit(o));
        mid.addView(title);
        if (art != null) {
            mid.addView(a.oneLine(Tmdb.summary(art), 13, a.th.text));
            mid.addView(a.oneLine("Kayıtlı ad: " + o.optString("name"), 12, a.th.dim));
        } else {
            mid.addView(a.oneLine(url, 13, a.th.dim));
            String state = posterState(o);
            if (state != null) mid.addView(a.oneLine(state, 12, a.th.dim));
        }
        LinearLayout chosen = a.line(); chosen.setPadding(0, a.dp(6), 0, 0);
        TextView pick = tag((category.isEmpty() ? "Kategori seç" : category) + " ▾", true);
        pick.setMaxWidth(a.dp(120)); pick.setPadding(a.dp(9), a.dp(5), a.dp(9), a.dp(5));
        pick.setOnClickListener(v -> pickCategory(category, value -> setCategory(id, value), this::render));
        chosen.addView(pick, a.margins(-2, -2, 0, 0, 6, 0));
        if (wantsArt(o) && tmdb.ready()) {
            TextView change = tag("Afiş seç", false); change.setPadding(a.dp(9), a.dp(5), a.dp(9), a.dp(5));
            change.setOnClickListener(v -> pickPoster(id));
            chosen.addView(change);
        }
        mid.addView(chosen);
        LinearLayout info = a.line(); info.setPadding(0, a.dp(6), 0, 0);
        String format = o.optString("type").equals("list") ? "LİSTE" : o.optString("format", "LINK").equals("LINK") ? "LİNK" : o.optString("format");
        info.addView(tag(format, false), a.margins(-2, -2, 0, 0, 6, 0));
        long time = o.optLong("time");
        info.addView(a.oneLine((o.optBoolean("tv") ? "✓ TV'de • " : "") + (System.currentTimeMillis() - time < 60000 ? "şimdi"
            : String.valueOf(DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS))),
            12, a.th.dim), BaseActivity.lp(0, -2, 1));
        mid.addView(info);
        LinearLayout actions = a.line(); actions.setGravity(Gravity.END);
        actions.addView(a.iconButton(R.drawable.i_play, "Oynat", v -> play(o)), BaseActivity.lp(a.dp(42), a.dp(44), 0));
        actions.addView(a.iconButton(R.drawable.i_copy, "Kopyala", v -> a.copy(url)), BaseActivity.lp(a.dp(44), a.dp(44), 0));
        actions.addView(a.iconButton(R.drawable.i_edit, "Düzenle", v -> edit(o)), BaseActivity.lp(a.dp(44), a.dp(44), 0));
        actions.addView(a.iconButton(R.drawable.i_trash, "Sil", v -> { delete(Collections.singleton(id)); render(); }), BaseActivity.lp(a.dp(44), a.dp(44), 0));
        mid.addView(actions);
        card.addView(mid, BaseActivity.lp(0, -2, 1));
        return card;
    }
    private void play(JSONObject o) {
        if (o.optString("type").equals("list")) { a.toast("Kategorili liste Sparky TV'de açılır"); return; }
        BrowserActivity.Tab t = new BrowserActivity.Tab();
        t.title = o.optString("name");
        a.choosePlayer(t, new BrowserActivity.Media(o.optString("url"), o.optString("format", "LINK"), null, null));
    }
    private void delete(Set<String> ids) {
        JSONArray all = items(), out = new JSONArray();
        for (int i = 0; i < all.length(); i++) if (!ids.contains(all.optJSONObject(i).optString("id"))) out.put(all.opt(i));
        save(out);
    }
    private void deleteSelected() {
        if (selected.isEmpty()) { a.toast("Önce link işaretle"); return; }
        Set<String> ids = new HashSet<>(selected);
        if (ids.size() == 1) { delete(ids); render(); return; }
        a.ask().setTitle(ids.size() + " link silinsin mi?").setPositiveButton("Sil", (d, w) -> { delete(ids); render(); })
            .setNegativeButton("Vazgeç", null).show();
    }
    private void setCategory(String id, String category) {
        JSONArray all = items();
        JSONObject o = find(all, "id", id);
        if (o != null && !o.optString("category").equals(category)) {
            Store.set(o, "category", category); Store.set(o, "tv", false); save(all);
        }
        render();
        lookup();
    }

    // ---------- Yedekleme ----------
    private void askBackup() {
        a.ask().setTitle("Linkler yedeklensin mi?")
            .setMessage(items().length() + " link ve kategorilerin \"İndirilenler/" + LinkBackup.FOLDER + "\" klasörüne kaydedilecek.\n\n"
                + "Dosya şifresizdir: dosyalarına erişebilen linkleri görebilir. TMDB anahtarı ve TV eşleşmesi yedeğe girmez.")
            .setPositiveButton("Yedekle", (d, w) -> backup()).setNegativeButton("Vazgeç", null).show();
    }
    private void backup() {
        if (!a.storageAllowed()) return;
        String text;
        try { text = LinkBackup.build(items(), categories(), Integer.parseInt(a.store.text("film_" + a.myId, "0"))); }
        catch (JSONException e) { a.toast("Yedek hazırlanamadı"); return; }
        new Thread(() -> {
            String name = null;
            try { name = LinkBackup.write(a.getApplicationContext(), text); }
            catch (IOException | RuntimeException e) { /* aşağıda bildirilir */ }
            String made = name;
            main.post(() -> {
                if (a.isDestroyed()) return;
                if (made == null) { a.toast("Yedek kaydedilemedi"); return; }
                a.ask().setTitle("Yedek alındı").setMessage("İndirilenler/" + LinkBackup.FOLDER + "/" + made)
                    .setPositiveButton("Tamam", null).show();
            });
        }).start();
    }
    /** Dosya seçicide seçilen yedek okunur ve nasıl yükleneceği sorulur. */
    void restore(android.net.Uri file) {
        new Thread(() -> {
            LinkBackup.Content content = null;
            String error = "Dosya okunamadı";
            try { content = LinkBackup.read(a.getApplicationContext(), file); }
            catch (IOException e) { error = e.getMessage(); }
            catch (RuntimeException e) { /* hata iletisi hazır */ }
            LinkBackup.Content got = content;
            String message = error;
            main.post(() -> {
                if (a.isDestroyed()) return;
                if (got == null) { a.toast(message); return; }
                if (got.valid() == 0) { a.toast("Yedekte link bulunamadı"); return; }
                if (items().length() == 0) { apply(got, false); return; }
                a.ask().setTitle("Yedekte " + got.valid() + " link var")
                    .setItems(new String[]{"Birleştir (listemdekiler kalır)", "Listemi yedekle değiştir"}, (d, which) -> {
                        if (which == 0) apply(got, false);
                        else a.ask().setTitle("Şimdiki liste silinsin mi?")
                            .setMessage(items().length() + " link silinip yerine yedekteki liste gelecek.")
                            .setPositiveButton("Değiştir", (x, y) -> apply(got, true)).setNegativeButton("Vazgeç", null).show();
                    }).setNegativeButton("Vazgeç", null).show();
            });
        }).start();
    }
    private void apply(LinkBackup.Content content, boolean replace) {
        if (sending) { a.toast("Aktarma bitince yeniden dene"); return; }
        JSONArray old = replace ? new JSONArray() : items(), out = new JSONArray();
        List<String> names = replace ? new ArrayList<>() : categories();
        Set<String> urls = new HashSet<>(), ids = new HashSet<>();
        for (int i = 0; i < old.length(); i++) {
            urls.add(old.optJSONObject(i).optString("url"));
            ids.add(old.optJSONObject(i).optString("id"));
        }
        for (String c : content.categories) Restore.category(names, c);
        List<String> incoming = new ArrayList<>();
        for (JSONObject o : content.links) incoming.add(o.optString("url"));
        List<Integer> chosen = Restore.pick(incoming, urls, LIMIT - old.length());
        if (chosen.isEmpty()) { a.toast(old.length() >= LIMIT ? "Liste dolu (" + LIMIT + " link)" : "Yedekteki linkler zaten listede"); return; }
        int film = Math.max(content.film, replace ? 0 : Integer.parseInt(a.store.text("film_" + a.myId, "0")));
        a.store.setText("film_" + a.myId, String.valueOf(film));
        for (int i = 0; i < old.length(); i++) out.put(old.opt(i));
        for (int n : chosen) {
            JSONObject o = content.links.get(n);
            String id = o.optString("id");
            if (!id.matches("[a-zA-Z0-9_-]{1,40}") || !ids.add(id)) { id = Store.newId(); ids.add(id); Store.set(o, "id", id); }
            Store.set(o, "category", Restore.category(names, o.optString("category")));
            if (o.optString("name").isEmpty()) Store.set(o, "name", filmName(out));
            out.put(o);
        }
        saveCategories(names);
        save(out);
        selected.clear(); filter = null; unreachable.clear();
        a.toast(chosen.size() + " link geri yüklendi");
        render();
        lookup();
    }

    // ---------- Pencere parçaları ----------
    private LinearLayout titleRow(String text, View... actions) {
        LinearLayout row = a.line(); row.setPadding(a.dp(20), a.dp(16), a.dp(12), a.dp(8));
        row.addView(a.bold(text, 19), BaseActivity.lp(0, -2, 1));
        for (View v : actions) row.addView(v);
        return row;
    }
    private LinearLayout buttonRow(String no, View.OnClickListener onNo, String yes, TextView[] out, View.OnClickListener onYes) {
        LinearLayout row = a.line(); row.setPadding(0, a.dp(14), 0, a.dp(8));
        TextView cancel = footButton(no, false, onNo), ok = footButton(yes, true, onYes);
        row.addView(cancel, BaseActivity.lp(0, a.dp(50), 1));
        row.addView(ok, a.margins(0, a.dp(50), 10, 0, 0, 0));
        ((LinearLayout.LayoutParams) ok.getLayoutParams()).weight = 1.6f;
        if (out != null) out[0] = ok;
        return row;
    }
    private static void onText(EditText e, Consumer<String> changed) {
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) {}
            @Override public void afterTextChanged(Editable s) { changed.accept(s.toString()); }
        });
    }
    private static void limit(EditText e, int max) { e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)}); }

    // ---------- Ekle / düzenle ----------
    private void edit(JSONObject old) {
        String[] type = {old == null ? "auto" : old.optString("type", "auto")};
        String[] category = {old != null ? old.optString("category") : filter == null ? "" : filter};
        LinearLayout form = a.column(); form.setPadding(a.dp(18), 0, a.dp(18), a.dp(8));
        EditText name = a.field(old == null ? "Ad (boşsa Film 1, Film 2 …)" : "Ad", old == null ? "" : old.optString("name"),
            BaseActivity.PLAIN | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        limit(name, 80);
        EditText url = a.field("Link (http, https veya rtsp)", old == null ? "" : old.optString("url"),
            BaseActivity.PLAIN | InputType.TYPE_TEXT_VARIATION_URI);
        limit(url, 4000);
        url.setSingleLine(true);
        form.addView(name); form.addView(url);
        TextView error = a.label("", 13, a.th.dark ? 0xFFFCA5A5 : 0xFFB91C1C);

        LinearLayout segments = a.line();
        TextView[] segment = new TextView[TYPES.length];
        Runnable paint = () -> {
            for (int i = 0; i < TYPES.length; i++) {
                boolean on = TYPES[i].equals(type[0]);
                segment[i].setTextColor(on ? a.th.bg : a.th.text);
                segment[i].setBackground(on ? a.round(a.th.text, a.dp(19)) : outline(a.dp(19)));
            }
        };
        for (int i = 0; i < TYPES.length; i++) {
            final int n = i;
            segment[i] = a.pill(TYPE_NAMES[i], 0, a.th.text, v -> { type[0] = TYPES[n]; paint.run(); });
            segment[i].setTextSize(12); segment[i].setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            segment[i].setPadding(a.dp(2), 0, a.dp(2), 0); segment[i].setSingleLine(true);
            segments.addView(segment[i], a.margins(0, a.dp(40), i == 0 ? 0 : 6, 0, 0, 0));
            ((LinearLayout.LayoutParams) segment[i].getLayoutParams()).weight = i == 2 ? 1.5f : 1;
        }
        paint.run();
        form.addView(segments, a.margins(-1, -2, 0, 5, 0, 5));

        LinearLayout row = a.line(); row.setBackground(a.round(a.th.card, a.dp(16))); row.setPadding(a.dp(16), a.dp(14), a.dp(12), a.dp(14));
        row.addView(a.label("Kategori", 14, a.th.dim), BaseActivity.lp(0, -2, 1));
        TextView chosen = a.bold(category[0].isEmpty() ? "Seçilmedi" : category[0], 15);
        row.addView(chosen);
        ImageView arrow = a.icon(R.drawable.i_down, a.th.dim); arrow.setRotation(-90);
        row.addView(arrow, a.margins(a.dp(20), a.dp(20), 6, 0, 0, 0));
        row.setOnClickListener(v -> pickCategory(category[0], c -> category[0] = c, () -> {
            // Pencerede kategori silinmiş veya adı değişmiş olabilir.
            if (!category[0].isEmpty() && !categories().contains(category[0])) {
                JSONObject fresh = old == null ? null : find(items(), "id", old.optString("id"));
                category[0] = fresh == null ? "" : fresh.optString("category");
            }
            chosen.setText(category[0].isEmpty() ? "Seçilmedi" : category[0]);
            render();
        }));
        form.addView(row, a.margins(-1, -2, 0, 5, 0, 5));
        form.addView(error, a.margins(-1, -2, 4, 2, 0, 0));
        error.setVisibility(View.GONE);
        onText(url, s -> error.setVisibility(View.GONE));

        Dialog[] d = new Dialog[1];
        form.addView(buttonRow("İptal", v -> d[0].dismiss(), "Kaydet", null, v -> {
            String link = url.getText().toString().trim(), title = LinkBook.cut(name.getText().toString(), 80);
            JSONArray all = items();
            JSONObject same = find(all, "url", link);
            String problem = !LinkBook.validUrl(link) ? "Geçerli bir link yaz (http, https veya rtsp ile başlamalı)."
                : same != null && (old == null || !same.optString("id").equals(old.optString("id"))) ? "Bu link zaten listede." : null;
            if (problem != null) { error.setText(problem); error.setVisibility(View.VISIBLE); return; }
            if (old == null) {
                if (!add(title, link, type[0], category[0], LinkBook.format(link))) return;
            } else {
                JSONObject o = find(all, "id", old.optString("id"));
                if (o != null) {
                    if (title.isEmpty()) title = filmName(all);
                    boolean newLink = !o.optString("url").equals(link);
                    if (newLink || !o.optString("name").equals(title) || !o.optString("type").equals(type[0])
                            || !o.optString("category").equals(category[0])) Store.set(o, "tv", false);
                    // Ad değişince afiş yeni ada göre yeniden aranır.
                    if (!o.optString("name").equals(title)) { o.remove("art"); o.remove("artFor"); o.remove("artOff"); }
                    Store.set(o, "name", title); Store.set(o, "url", link); Store.set(o, "type", type[0]); Store.set(o, "category", category[0]);
                    if (newLink) Store.set(o, "format", LinkBook.format(link));
                    save(all);
                }
            }
            d[0].dismiss();
            filter = null;
            a.toast(old == null ? "Listeye eklendi" : "Kaydedildi");
            render();
            lookup();
        }));
        d[0] = a.panel(titleRow(old == null ? "Link ekle" : "Linki düzenle"), form, null, -2);
    }

    // ---------- Kategoriler ----------
    private void pickCategory(String current, Consumer<String> choose, Runnable closed) {
        boolean[] manage = {false};
        int[] renaming = {-1};
        String[] selectedName = {current};
        LinearLayout list = a.column(); list.setPadding(a.dp(16), a.dp(4), a.dp(16), a.dp(4));
        TextView mode = a.bold("Sırala / sil", 14); mode.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(10));
        ImageView close = a.iconButton(R.drawable.i_close, "Kapat", null);
        close.setLayoutParams(BaseActivity.lp(a.dp(44), a.dp(44), 0));
        LinearLayout head = titleRow("Kategori seç", mode, close);
        TextView heading = (TextView) head.getChildAt(0);

        LinearLayout foot = a.line(); foot.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(14));
        EditText input = a.field("Yeni kategori yaz", "", BaseActivity.PLAIN | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        limit(input, 40);
        input.setSingleLine(true);
        foot.addView(input, BaseActivity.lp(0, -2, 1));
        Dialog[] d = new Dialog[1];
        Runnable[] fill = new Runnable[1];
        Runnable reset = () -> { renaming[0] = -1; input.setText(""); input.setHint("Yeni kategori yaz"); };
        TextView addButton = footButton("+ Ekle", true, null);
        addButton.setPadding(a.dp(16), 0, a.dp(16), 0);
        foot.addView(addButton, a.margins(-2, a.dp(48), 8, 0, 0, 0));

        Consumer<String> done = c -> { choose.accept(c); d[0].dismiss(); };
        addButton.setOnClickListener(v -> {
            String text = LinkBook.cut(input.getText().toString(), 40);
            if (text.isEmpty()) { a.toast("Kategori adı yaz"); return; }
            List<String> c = categories();
            int same = LinkBook.find(c, text);
            if (renaming[0] >= 0 && renaming[0] < c.size()) {
                if (same >= 0 && same != renaming[0]) { a.toast("Bu kategori zaten var"); return; }
                String was = c.set(renaming[0], text);
                saveCategories(c);
                move(was, text);
                if (selectedName[0].equals(was)) { selectedName[0] = text; choose.accept(text); }
                reset.run(); addButton.setText("+ Ekle");
            } else {
                String result = same >= 0 ? c.get(same) : text;
                if (same < 0) { c.add(text); saveCategories(c); }
                if (!manage[0]) { done.accept(result); return; }
                reset.run();
            }
            fill[0].run();
        });
        fill[0] = () -> {
            list.removeAllViews();
            heading.setText(manage[0] ? "Kategorileri düzenle" : "Kategori seç");
            mode.setText(manage[0] ? "Bitti" : "Sırala / sil");
            addButton.setText(renaming[0] >= 0 ? "Kaydet" : "+ Ekle");
            List<String> c = categories();
            if (!manage[0]) list.addView(categoryRow("–", "Kategorisiz", selectedName[0].isEmpty(), v -> done.accept("")),
                a.margins(-1, -2, 0, 0, 0, 7));
            for (int i = 0; i < c.size(); i++) {
                final int n = i;
                String value = c.get(i);
                LinearLayout row = categoryRow(String.valueOf(i + 1), value, !manage[0] && value.equals(selectedName[0]),
                    manage[0] ? null : v -> done.accept(value));
                if (manage[0]) {
                    row.addView(rowButton(R.drawable.i_down, "Yukarı taşı", 180, i > 0, v -> {
                        List<String> now = categories(); if (LinkBook.move(now, n, -1)) saveCategories(now); reset.run(); fill[0].run(); }));
                    row.addView(rowButton(R.drawable.i_down, "Aşağı taşı", 0, i < c.size() - 1, v -> {
                        List<String> now = categories(); if (LinkBook.move(now, n, 1)) saveCategories(now); reset.run(); fill[0].run(); }));
                    row.addView(rowButton(R.drawable.i_edit, "Adını değiştir", 0, true, v -> {
                        renaming[0] = n; input.setText(value); input.setSelection(input.length()); input.setHint("Yeni ad");
                        addButton.setText("Kaydet"); input.requestFocus(); }));
                    row.addView(rowButton(R.drawable.i_trash, "Kategoriyi sil", 0, true, v -> {
                        List<String> now = categories(); now.remove(value); saveCategories(now);
                        // Linkler silinmez, kategorisiz kalır.
                        move(value, "");
                        if (selectedName[0].equals(value)) { selectedName[0] = ""; choose.accept(""); }
                        reset.run(); fill[0].run(); }));
                }
                list.addView(row, a.margins(-1, -2, 0, 0, 0, 7));
            }
        };
        mode.setOnClickListener(v -> { manage[0] = !manage[0]; reset.run(); fill[0].run(); });
        fill[0].run();
        d[0] = a.panel(head, list, foot, 0);
        close.setOnClickListener(v -> d[0].dismiss());
        // panel() kapanınca kendi listesinden düşer; ardından çağıran ekran yenilenir.
        d[0].getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { main.post(closed); }
        });
    }
    /** Kategori adı değişince veya silinince o kategorideki linkleri taşır. */
    private void move(String from, String to) {
        JSONArray all = items();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o.optString("category").equals(from)) { Store.set(o, "category", to); Store.set(o, "tv", false); }
        }
        save(all);
        if (from.equals(filter)) filter = to;
    }
    private LinearLayout categoryRow(String number, String text, boolean on, View.OnClickListener click) {
        LinearLayout row = a.line(); row.setMinimumHeight(a.dp(48)); row.setPadding(a.dp(10), 0, a.dp(8), 0);
        GradientDrawable g = a.round(a.th.card, a.dp(14));
        if (on) g.setStroke(a.dp(2), a.th.text);
        row.setBackground(g);
        TextView no = a.label(number, 12, on ? a.th.bg : a.th.text); no.setGravity(Gravity.CENTER);
        no.setBackground(a.round(on ? a.th.text : a.th.line, a.dp(12)));
        row.addView(no, a.margins(a.dp(24), a.dp(24), 0, 0, 10, 0));
        TextView name = a.oneLine(text, 15, a.th.text); name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        row.addView(name, BaseActivity.lp(0, -2, 1));
        if (on) row.addView(a.icon(R.drawable.i_check, a.th.text), BaseActivity.lp(a.dp(22), a.dp(22), 0));
        if (click != null) row.setOnClickListener(click);
        return row;
    }
    private View rowButton(int res, String description, int rotation, boolean enabled, View.OnClickListener click) {
        ImageView i = a.iconButton(res, description, click);
        i.setRotation(rotation); i.setPadding(a.dp(7), a.dp(7), a.dp(7), a.dp(7));
        i.setEnabled(enabled); i.setAlpha(enabled ? 1f : 0.25f);
        i.setLayoutParams(BaseActivity.lp(a.dp(36), a.dp(40), 0));
        return i;
    }

    // ---------- TMDB afişleri ----------
    /** Canlı yayın kategorilerinde ve kanal listelerinde afiş kullanılmaz. */
    private static boolean wantsArt(JSONObject o) {
        String category = o.optString("category");
        return !o.optString("type").equals("list") && !LinkBook.same(category, "Spor") && !LinkBook.same(category, "Haber")
            && !LinkBook.same(category, "Kamera");
    }
    private static JSONObject artOf(JSONObject o) { return wantsArt(o) ? o.optJSONObject("art") : null; }
    private String posterState(JSONObject o) {
        if (!wantsArt(o)) return null;
        if (!tmdb.ready()) return "Afiş için TMDB anahtarı gerekli";
        if (badKey) return "TMDB anahtarı geçersiz";
        if (o.optBoolean("artOff")) return "Afiş kullanılmıyor";
        if (unreachable.contains(searchId(o))) return "TMDB'ye ulaşılamadı";
        if (searching.contains(searchId(o))) return "Afiş aranıyor…";
        return "Afiş bulunamadı";
    }
    private static String searchId(JSONObject o) { return o.optString("id") + "\n" + o.optString("name"); }
    /** Henüz aranmamış kayıtların afişini sırayla arar. */
    private void lookup() {
        if (!tmdb.ready() || badKey || posters.isShutdown()) return;
        JSONArray all = items();
        boolean queued = false;
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            String id = o.optString("id"), name = o.optString("name"), search = searchId(o);
            if (!wantsArt(o) || o.has("art") || o.optBoolean("artOff") || name.equals(o.optString("artFor"))
                    || searching.contains(search) || unreachable.contains(search)) continue;
            Titles.Query query = Titles.clean(name);
            if (query.text.isEmpty()) continue;
            searching.add(search);
            queued = true;
            String key = tmdb.key();
            posters.execute(() -> {
                JSONObject match = null;
                Tmdb.Problem failure = null;
                try { match = Tmdb.best(query, tmdb.search(query.text)); }
                catch (Tmdb.Problem e) { failure = e; }
                catch (IOException e) { failure = new Tmdb.Problem("TMDB'ye ulaşılamadı", false); }
                JSONObject found = match;
                Tmdb.Problem problem = failure;
                main.post(() -> {
                    searching.remove(search);
                    if (a.isDestroyed() || !key.equals(tmdb.key())) return;
                    if (problem != null) {
                        unreachable.add(search);
                        if (problem.badKey && !badKey) { badKey = true; a.toast(problem.getMessage()); }
                    } else searched(id, name, found);
                    render();
                });
            });
        }
        if (queued) render();
    }
    private void searched(String id, String name, JSONObject match) {
        JSONArray all = items();
        JSONObject o = find(all, "id", id);
        // Arama sürerken ad değiştiyse veya elle seçim yapıldıysa sonuç kullanılmaz.
        if (o == null || !o.optString("name").equals(name) || o.has("art") || o.optBoolean("artOff")) return;
        Store.set(o, "artFor", name);
        if (match != null && !match.optString("poster").isEmpty()) { Store.set(o, "art", match); Store.set(o, "tv", false); }
        save(all);
    }
    private void choosePoster(String id, JSONObject art) {
        JSONArray all = items();
        JSONObject o = find(all, "id", id);
        if (o == null) return;
        if (art == null) { o.remove("art"); Store.set(o, "artOff", true); }
        else { Store.set(o, "art", art); o.remove("artOff"); }
        Store.set(o, "artFor", o.optString("name")); Store.set(o, "tv", false);
        save(all);
        render();
    }
    private void pickPoster(String id) {
        JSONObject o = find(items(), "id", id);
        if (o == null || posters.isShutdown()) return;
        Dialog[] d = new Dialog[1];
        ImageView close = a.iconButton(R.drawable.i_close, "Kapat", v -> d[0].dismiss());
        close.setLayoutParams(BaseActivity.lp(a.dp(44), a.dp(44), 0));
        LinearLayout head = a.column();
        head.addView(titleRow("Afiş seç", close));
        LinearLayout bar = a.line(); bar.setPadding(a.dp(16), 0, a.dp(16), a.dp(6));
        EditText input = a.field("Film veya dizi adı", Titles.clean(o.optString("name")).text, BaseActivity.PLAIN);
        limit(input, 80); input.setSingleLine(true); input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        bar.addView(input, BaseActivity.lp(0, -2, 1));
        TextView go = footButton("Ara", true, null); go.setPadding(a.dp(18), 0, a.dp(18), 0);
        bar.addView(go, a.margins(-2, a.dp(48), 8, 0, 0, 0));
        head.addView(bar);
        LinearLayout list = a.column(); list.setPadding(a.dp(16), a.dp(4), a.dp(16), a.dp(8));
        LinearLayout foot = a.line(); foot.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(14));
        foot.addView(footButton("Afiş kullanma", false, v -> { choosePoster(id, null); d[0].dismiss(); }), BaseActivity.lp(0, a.dp(48), 1));

        int[] latest = {0};
        Runnable run = () -> {
            String text = input.getText().toString().trim();
            list.removeAllViews();
            if (text.isEmpty()) { list.addView(note("Aranacak adı yaz")); return; }
            list.addView(note("Aranıyor…"));
            int ticket = ++latest[0];
            // Elle arama, sıradaki otomatik aramaları beklemez.
            background.execute(() -> {
                List<JSONObject> results = null;
                String error = null;
                try { results = tmdb.search(text); }
                catch (Tmdb.Problem e) { error = e.getMessage(); }
                catch (IOException e) { error = "TMDB'ye ulaşılamadı"; }
                List<JSONObject> got = results;
                String message = error;
                main.post(() -> {
                    if (a.isDestroyed() || ticket != latest[0] || !d[0].isShowing()) return;
                    list.removeAllViews();
                    if (message != null) { list.addView(note(message)); return; }
                    if (got.isEmpty()) { list.addView(note("Sonuç bulunamadı. Adı kısaltıp yeniden dene.")); return; }
                    for (JSONObject art : got) list.addView(result(art, v -> { choosePoster(id, art); d[0].dismiss(); }),
                        a.margins(-1, -2, 0, 0, 0, 9));
                });
            });
        };
        go.setOnClickListener(v -> run.run());
        input.setOnEditorActionListener((v, action, event) -> { run.run(); return true; });
        d[0] = a.panel(head, list, foot, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.85f));
        // Aktarma sürerken arka plan sırası doludur; bu durumda kullanıcı bilgilendirilir.
        if (sending) list.addView(note("Aktarma bitince Ara'ya bas."));
        else run.run();
    }
    private TextView note(String text) {
        TextView t = a.label(text, 14, a.th.dim); t.setGravity(Gravity.CENTER); t.setPadding(a.dp(10), a.dp(30), a.dp(10), a.dp(30));
        return t;
    }
    private View result(JSONObject art, View.OnClickListener click) {
        LinearLayout row = a.line(); row.setBackground(a.round(a.th.card, a.dp(16))); row.setPadding(a.dp(9), a.dp(9), a.dp(9), a.dp(9));
        FrameLayout poster = new FrameLayout(a); poster.setBackground(a.round(a.th.line, a.dp(8))); poster.setClipToOutline(true);
        ImageView picture = new ImageView(a); picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        Tmdb.show(art.optString("poster"), picture, () -> {});
        row.addView(poster, a.margins(a.dp(56), a.dp(84), 0, 0, 11, 0));
        LinearLayout text = a.column();
        TextView title = a.bold(art.optString("title"), 15); title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(title);
        text.addView(a.label(Tmdb.summary(art), 13, a.th.dim));
        if (art.optString("poster").isEmpty()) text.addView(a.label("Afişi yok", 12, a.th.dim));
        row.addView(text, BaseActivity.lp(0, -2, 1));
        row.setOnClickListener(click);
        return row;
    }
    private void keySheet() {
        if (posters.isShutdown()) return;
        LinearLayout form = a.column(); form.setPadding(a.dp(18), 0, a.dp(18), a.dp(8));
        form.addView(a.label("themoviedb.org hesabında Ayarlar → API bölümünden aldığın anahtarı yapıştır. "
            + "Anahtar yalnızca bu telefonda kalır; aradığın film ve dizi adları TMDB'ye gönderilir.", 14, a.th.dim));
        EditText key = a.field(tmdb.ready() ? "Kayıtlı anahtar var; değiştirmek için yenisini yapıştır" : "API anahtarı veya okuma erişim jetonu", "",
            BaseActivity.PLAIN | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        limit(key, 2000); key.setSingleLine(true);
        form.addView(key);
        TextView error = a.label("", 13, a.th.dark ? 0xFFFCA5A5 : 0xFFB91C1C);
        error.setVisibility(View.GONE);
        form.addView(error);
        Dialog[] d = new Dialog[1];
        TextView[] ok = new TextView[1];
        form.addView(buttonRow("Kapat", v -> d[0].dismiss(), "Kaydet ve afişleri bul", ok, v -> {
            // Kopyalarken araya giren boşluklar atılır.
            String value = key.getText().toString().replaceAll("\\s", "");
            if (value.isEmpty() && tmdb.ready()) value = tmdb.key();
            if (!Tmdb.looksValid(value)) {
                error.setText("Bu bir TMDB anahtarına benzemiyor. 32 haneli API anahtarını ya da uzun okuma erişim jetonunu yapıştır.");
                error.setVisibility(View.VISIBLE); return;
            }
            if (sending) { error.setText("Aktarma bitince yeniden dene"); error.setVisibility(View.VISIBLE); return; }
            String entered = value;
            ok[0].setEnabled(false); ok[0].setText("Denetleniyor…"); error.setVisibility(View.GONE);
            background.execute(() -> {
                String failure = null;
                try { Tmdb.check(entered); }
                catch (IOException e) { failure = e.getMessage(); }
                String message = failure;
                main.post(() -> {
                    if (a.isDestroyed() || !d[0].isShowing()) return;
                    if (message != null) {
                        ok[0].setEnabled(true); ok[0].setText("Kaydet ve afişleri bul");
                        error.setText(message); error.setVisibility(View.VISIBLE); return;
                    }
                    tmdb.setKey(entered);
                    badKey = false; unreachable.clear();
                    forgetMisses();
                    d[0].dismiss();
                    a.toast("TMDB anahtarı kaydedildi");
                    render();
                    lookup();
                });
            });
        }));
        if (tmdb.ready()) {
            TextView remove = a.pill("Anahtarı sil", 0, a.th.text, v -> { tmdb.setKey(""); badKey = false; d[0].dismiss(); render(); });
            form.addView(remove);
        }
        TextView notice = a.label(Titles.NOTICE, 12, a.th.dim); notice.setPadding(0, a.dp(8), 0, a.dp(6));
        form.addView(notice);
        d[0] = a.panel(titleRow("TMDB afişleri"), form, null, -2);
    }
    /** "Afişleri bul" daha önce bulunamayanları da yeniden dener. */
    private void forgetMisses() {
        JSONArray all = items();
        for (int i = 0; i < all.length(); i++) if (!all.optJSONObject(i).has("art")) all.optJSONObject(i).remove("artFor");
        save(all);
    }

    // ---------- TV ile eşleşme ----------
    private void pairing() {
        LinearLayout form = a.column(); form.setPadding(a.dp(18), 0, a.dp(18), a.dp(8));
        form.addView(a.label("TV'de Sparky TV açık olsun, eşleştirme ekranında dursun.", 14, a.th.dim));
        LinearLayout list = a.column(); list.setPadding(0, a.dp(8), 0, a.dp(4));
        form.addView(list);
        EditText address = a.field("Bulunamazsa TV'nin IP adresi", "", BaseActivity.PLAIN | InputType.TYPE_TEXT_VARIATION_URI);
        EditText code = a.field("TV'deki 6 haneli kod", "", InputType.TYPE_CLASS_NUMBER);
        limit(code, 6);
        form.addView(address); form.addView(code);
        TextView error = a.label("", 13, a.th.dark ? 0xFFFCA5A5 : 0xFFB91C1C);
        error.setVisibility(View.GONE);
        form.addView(error);
        String[] picked = {null};
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            List<Tv.Found> all;
            synchronized (tv.found) { all = new ArrayList<>(tv.found.values()); }
            if (all.isEmpty()) list.addView(a.label("TV aranıyor…", 13, a.th.dim));
            boolean known = false;
            for (Tv.Found f : all) if (f.name.equals(picked[0])) known = true;
            if (!known) picked[0] = all.isEmpty() ? null : all.get(0).name;
            for (Tv.Found f : all) {
                boolean on = f.name.equals(picked[0]);
                LinearLayout row = a.column(); row.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
                GradientDrawable g = a.round(a.th.card, a.dp(16));
                if (on) g.setStroke(a.dp(2), Theme.ACCENT);
                row.setBackground(g);
                row.addView(a.bold(f.name, 15)); row.addView(a.label("Wi‑Fi'de bulundu", 12, a.th.dim));
                row.setOnClickListener(v -> { picked[0] = f.name; address.setText(""); fill[0].run(); });
                list.addView(row, a.margins(-1, -2, 0, 3, 0, 3));
            }
        };
        Dialog[] d = new Dialog[1];
        TextView[] ok = new TextView[1];
        form.addView(buttonRow("İptal", v -> d[0].dismiss(), "Eşleştir", ok, v -> {
            String typed = address.getText().toString().trim(), digits = code.getText().toString().trim();
            Tv.Found target = null;
            if (!typed.isEmpty()) target = Tv.manual(typed);
            else if (picked[0] != null) target = tv.found.get(picked[0]);
            String problem = !typed.isEmpty() && target == null ? "Ev ağındaki bir IP adresi yaz (örnek: 192.168.1.34)"
                : target == null ? "TV henüz bulunamadı. Biraz bekle ya da IP adresini yaz."
                : !digits.matches("\\d{6}") ? "TV'deki 6 haneli kodu yaz" : null;
            if (problem != null) { error.setText(problem); error.setVisibility(View.VISIBLE); return; }
            Tv.Found chosen = target;
            error.setVisibility(View.GONE);
            ok[0].setEnabled(false); ok[0].setText("Bağlanıyor…");
            background.execute(() -> {
                String failure = null;
                try { tv.pair(chosen, digits); }
                catch (Tv.Problem e) { failure = e.getMessage(); }
                catch (IOException e) { failure = "TV'ye ulaşılamadı"; }
                String result = failure;
                main.post(() -> {
                    if (a.isDestroyed()) return;
                    if (result == null) { d[0].dismiss(); a.toast(tv.name() + " bağlandı"); render(); return; }
                    ok[0].setEnabled(true); ok[0].setText("Eşleştir");
                    error.setText(result); error.setVisibility(View.VISIBLE);
                });
            });
        }));
        d[0] = a.panel(titleRow("Sparky TV'ye bağlan"), form, null, -2);
        fill[0].run();
        tv.search(fill[0]);
        d[0].getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { tv.stopSearch(); }
        });
    }

    // ---------- Aktarma ----------
    private void send() {
        if (sending) return;
        if (selected.isEmpty()) { a.toast("Önce link işaretle"); return; }
        if (!tv.paired()) { pairing(); return; }
        List<JSONObject> chosen = new ArrayList<>();
        // Ekrandaki sırayla, süzgeç dışında kalan seçili linkler de dahil.
        String current = filter; filter = null;
        for (JSONObject o : visible()) if (selected.contains(o.optString("id"))) chosen.add(o);
        filter = current;
        sending = true; progress = "";
        tv.recheck();
        render();
        background.execute(() -> {
            int done = 0, failed = 0;
            String stop = null, firstError = null;
            for (int i = 0; i < chosen.size() && stop == null; i++) {
                JSONObject o = chosen.get(i);
                String step = (i + 1) + "/" + chosen.size();
                main.post(() -> { progress = step; render(); });
                try {
                    // Yalnızca ad, link, tür, kategori ve varsa afiş bilgisi gönderilir.
                    JSONObject art = artOf(o);
                    JSONObject one = new JSONObject().put("id", o.optString("id")).put("name", art == null ? o.optString("name") : art.optString("title"))
                        .put("url", o.optString("url")).put("type", o.optString("type", "auto")).put("category", o.optString("category"));
                    if (art != null) one.put("art", new JSONObject().put("poster", art.optString("poster")).put("backdrop", art.optString("backdrop"))
                        .put("year", art.optString("year")).put("score", art.optString("score")).put("kind", art.optString("kind"))
                        .put("overview", art.optString("overview")));
                    JSONObject result = new JSONObject(tv.request("/add", new JSONObject().put("sources", new JSONArray().put(one)).toString(), 90000))
                        .getJSONArray("results").getJSONObject(0);
                    if (result.optBoolean("ok")) { done++; main.post(() -> sent(o)); }
                    else {
                        failed++;
                        if (firstError == null) firstError = o.optString("name") + ": " + result.optString("error", "Eklenemedi");
                    }
                } catch (Tv.Problem e) { stop = e.getMessage(); }
                catch (IOException | JSONException e) { stop = "Aktarılamadı"; }
            }
            String message = stop != null ? (done > 0 ? done + " link aktarıldı. " : "") + stop
                : failed == 0 ? done + " link Sparky TV'ye aktarıldı"
                : done + " link aktarıldı, " + failed + " aktarılamadı. " + firstError;
            main.post(() -> {
                sending = false;
                tv.stopSearch();
                if (a.isDestroyed()) return;
                Toast.makeText(a, message, Toast.LENGTH_LONG).show();
                render();
            });
        });
    }
    private void sent(JSONObject was) {
        JSONArray all = items();
        JSONObject o = find(all, "id", was.optString("id"));
        selected.remove(was.optString("id"));
        // Aktarım sürerken değiştirildiyse "TV'de" işareti konmaz.
        if (o != null && TextUtils.equals(o.optString("url"), was.optString("url")) && TextUtils.equals(o.optString("name"), was.optString("name"))
                && TextUtils.equals(o.optString("category"), was.optString("category")) && TextUtils.equals(o.optString("type"), was.optString("type"))
                && TextUtils.equals(String.valueOf(artOf(o)), String.valueOf(artOf(was)))) {
            Store.set(o, "tv", true); save(all);
        }
        render();
    }
}
