package com.darkness.sparkybrowser;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Ortak görünüm parçaları: yazı, simge, kart ve alttan açılan paneller. */
abstract class BaseActivity extends Activity {
    protected Theme th;
    private final List<Dialog> sheets = new ArrayList<>();

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    static GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(radius); return g;
    }
    TextView label(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    TextView bold(String s, int size) {
        TextView t = label(s, size, th.text); t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); return t;
    }
    TextView oneLine(String s, int size, int color) {
        TextView t = label(s, size, color); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); return t;
    }
    ImageView icon(int res, int color) {
        ImageView i = new ImageView(this); i.setImageResource(res); i.setImageTintList(ColorStateList.valueOf(color));
        i.setScaleType(ImageView.ScaleType.CENTER_INSIDE); return i;
    }
    ImageView iconButton(int res, String description, View.OnClickListener click) {
        ImageView i = icon(res, th.text); i.setPadding(dp(10), dp(10), dp(10), dp(10));
        i.setContentDescription(description); i.setOnClickListener(click);
        android.util.TypedValue v = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, v, true);
        i.setBackgroundResource(v.resourceId);
        return i;
    }
    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    LinearLayout.LayoutParams margins(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = lp(w, h, 0); p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p;
    }
    LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout line() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    View divider() { View v = new View(this); v.setBackgroundColor(th.line); v.setLayoutParams(lp(-1, dp(1), 0)); return v; }

    /** Alttan açılan, üst köşeleri yuvarlak panel. actions: başlığın sağındaki düğmeler. */
    Dialog sheet(String title, String subtitle, View body, View... actions) {
        Dialog d = new Dialog(this, th.dark ? android.R.style.Theme_Material_Dialog_NoActionBar : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout box = column();
        GradientDrawable bg = new GradientDrawable(); bg.setColor(th.bg);
        float r = dp(28); bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        if (title != null) {
            LinearLayout head = line(); head.setPadding(dp(22), dp(18), dp(14), dp(14));
            LinearLayout names = column();
            names.addView(bold(title, 22));
            if (subtitle != null) names.addView(label(subtitle, 13, th.dim));
            head.addView(names, lp(0, -2, 1));
            for (View a : actions) head.addView(a, lp(-2, dp(44), 0));
            box.addView(head); box.addView(divider());
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        box.addView(sv, lp(-1, 0, 1));
        // Panel içeriği kadar yer kaplar, en fazla ekranın %88'i.
        int width = getResources().getDisplayMetrics().widthPixels, max = (int) (getResources().getDisplayMetrics().heightPixels * 0.88f);
        box.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int wanted = box.getMeasuredHeight() + dp(8);
        d.setContentView(box);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.getDecorView().setPadding(0, 0, 0, 0);
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(-1, Math.min(wanted, max));
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        sheets.add(d);
        d.setOnDismissListener(x -> sheets.remove(d));
        d.show();
        return d;
    }
    /** Sabit başlık ve alt bölümlü panel. height: 0 içerik kadar, -2 içerikle birlikte büyür. closeSheets() ile kapanır. */
    Dialog panel(View head, View body, View foot, int height) {
        Dialog d = new Dialog(this, th.dark ? android.R.style.Theme_Material_Dialog_NoActionBar : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout box = column();
        GradientDrawable bg = new GradientDrawable(); bg.setColor(th.bg); bg.setStroke(dp(1), th.line);
        float r = dp(28); bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        if (head != null) box.addView(head);
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        box.addView(sv, height == -2 ? lp(-1, -2, 0) : lp(-1, 0, 1));
        if (foot != null) box.addView(foot);
        int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.88f);
        if (height == 0) {
            box.measure(View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            height = Math.min(box.getMeasuredHeight() + dp(8), max);
        }
        d.setContentView(box);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.getDecorView().setPadding(0, 0, 0, 0);
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(-1, height);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        sheets.add(d);
        d.setOnDismissListener(x -> sheets.remove(d));
        d.show();
        return d;
    }
    void closeSheets() { for (Dialog d : new ArrayList<>(sheets)) d.dismiss(); }
    /** Simge + başlık (+ açıklama) satırı. */
    LinearLayout item(int iconRes, String title, String sub, View end, View.OnClickListener click) {
        LinearLayout r = line(); r.setPadding(dp(20), dp(13), dp(16), dp(13));
        if (iconRes != 0) r.addView(icon(iconRes, th.text), margins(dp(24), dp(24), 0, 0, 18, 0));
        LinearLayout mid = column();
        mid.addView(label(title, 16, th.text));
        if (sub != null) mid.addView(label(sub, 13, th.dim));
        r.addView(mid, lp(0, -2, 1));
        if (end != null) r.addView(end);
        r.setOnClickListener(click);
        return r;
    }
    TextView pill(String text, int bg, int color, View.OnClickListener click) {
        TextView t = label(text, 15, color); t.setGravity(Gravity.CENTER);
        t.setPadding(dp(18), dp(11), dp(18), dp(11)); t.setBackground(round(bg, dp(24))); t.setOnClickListener(click);
        return t;
    }
    EditText field(String hint, String value, int type) {
        EditText e = new EditText(this); e.setHint(hint); e.setText(value); e.setInputType(type);
        e.setTextColor(th.text); e.setHintTextColor(th.dim); return boxed(e);
    }
    static final int PLAIN = InputType.TYPE_CLASS_TEXT;
    static final int SECRET = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    LinearLayout form(View... views) {
        LinearLayout l = column(); l.setPadding(dp(22), dp(10), dp(22), dp(6));
        for (View v : views) l.addView(v);
        return l;
    }
    Pop ask() { return new Pop(); }

    /** Alttan kart olarak açılan onay, seçim ve giriş penceresi. */
    final class Pop {
        private CharSequence title, message, yes, no;
        private View custom;
        private String[] items;
        private DialogInterface.OnClickListener onYes, onNo, onItem;
        private Runnable onClose;
        private boolean top, handle;
        TextView positive;

        Pop setTitle(CharSequence s) { title = s; return this; }
        Pop setMessage(CharSequence s) { message = s; return this; }
        Pop setView(View v) { custom = v; return this; }
        Pop setItems(String[] s, DialogInterface.OnClickListener c) { items = s; onItem = c; return this; }
        Pop setPositiveButton(CharSequence s, DialogInterface.OnClickListener c) { yes = s; onYes = c; return this; }
        Pop setNegativeButton(CharSequence s, DialogInterface.OnClickListener c) { no = s; onNo = c; return this; }
        Pop onClose(Runnable r) { onClose = r; return this; }
        Pop atTop() { top = true; return this; }
        /** Üstte küçük tutamaç çizgisi. */
        Pop withHandle() { handle = true; return this; }

        private TextView action(CharSequence s, boolean primary, View.OnClickListener c) {
            TextView t = pill(s.toString(), primary ? Theme.ACCENT : th.card, primary ? Color.WHITE : th.text, c);
            t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            GradientDrawable g = round(primary ? Theme.ACCENT : th.card, dp(24));
            if (!primary) g.setStroke(dp(1), th.line);
            t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), g, null));
            return t;
        }
        Dialog show() {
            Dialog d = new Dialog(BaseActivity.this, th.dark ? android.R.style.Theme_Material_Dialog_NoActionBar : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
            LinearLayout card = column();
            GradientDrawable bg = round(th.bg, dp(28)); bg.setStroke(dp(1), th.line);
            card.setBackground(bg); card.setPadding(0, dp(handle ? 10 : 22), 0, dp(16));
            if (handle) {
                View grip = new View(BaseActivity.this); grip.setBackground(round(th.dark ? 0x44FFFFFF : 0x33000000, dp(3)));
                LinearLayout.LayoutParams g = margins(dp(40), dp(4), 0, 0, 0, 16); g.gravity = Gravity.CENTER_HORIZONTAL;
                card.addView(grip, g);
            }
            LinearLayout body = column();
            if (title != null) {
                TextView t = bold(title.toString(), 19); t.setMaxLines(3); t.setEllipsize(TextUtils.TruncateAt.END);
                t.setPadding(dp(22), 0, dp(22), dp(8)); body.addView(t);
            }
            if (message != null) {
                TextView m = label(message.toString(), title == null ? 17 : 15, title == null ? th.text : th.dim);
                m.setLineSpacing(dp(3), 1); m.setPadding(dp(22), 0, dp(22), dp(6)); body.addView(m);
            }
            if (custom != null) body.addView(custom);
            if (items != null) for (int n = 0; n < items.length; n++) {
                final int index = n;
                TextView row = label(items[n], 16, th.text);
                row.setPadding(dp(18), dp(14), dp(18), dp(14));
                row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), round(th.card, dp(18)), null));
                row.setOnClickListener(v -> { if (onItem != null) onItem.onClick(d, index); d.dismiss(); });
                body.addView(row, margins(-1, -2, 14, 4, 14, 4));
            }
            ScrollView sv = new ScrollView(BaseActivity.this); sv.addView(body);
            card.addView(sv, lp(-1, -2, 0));
            LinearLayout buttons = line(); buttons.setPadding(dp(16), dp(14), dp(16), 0);
            if (no != null) buttons.addView(action(no, false, v -> { if (onNo != null) onNo.onClick(d, -2); d.dismiss(); }), margins(0, -2, 0, 0, 0, 0));
            if (yes != null) {
                positive = action(yes, true, v -> { if (onYes != null) onYes.onClick(d, -1); d.dismiss(); });
                buttons.addView(positive, margins(0, -2, no != null ? 10 : 0, 0, 0, 0));
            }
            for (int n = 0; n < buttons.getChildCount(); n++) {
                LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) buttons.getChildAt(n).getLayoutParams(); p.width = 0; p.weight = 1;
            }
            if (buttons.getChildCount() > 0) card.addView(buttons);
            FrameLayout frame = new FrameLayout(BaseActivity.this);
            frame.setPadding(dp(12), dp(12), dp(12), dp(12)); frame.addView(card);
            // Uzun içerikte düğmeler görünür kalsın diye yalnızca orta bölüm kaydırılır.
            sv.setLayoutParams(lp(-1, 0, 1));
            int width = getResources().getDisplayMetrics().widthPixels, max = (int) (getResources().getDisplayMetrics().heightPixels * 0.8f);
            frame.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            sv.measure(View.MeasureSpec.makeMeasureSpec(width - dp(24), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int natural = sv.getMeasuredHeight();
            sv.setLayoutParams(lp(-1, -2, 0));
            frame.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            boolean tall = frame.getMeasuredHeight() > max;
            if (tall) sv.setLayoutParams(lp(-1, Math.max(dp(80), natural - (frame.getMeasuredHeight() - max)), 0));
            d.setContentView(frame);
            Window w = d.getWindow();
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.getDecorView().setPadding(0, 0, 0, 0);
            w.setGravity(top ? Gravity.TOP : Gravity.BOTTOM);
            w.setLayout(-1, -2);
            w.setDimAmount(0.5f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            d.setOnDismissListener(x -> { if (onClose != null) onClose.run(); });
            d.show();
            return d;
        }
    }

    /** Giriş kutuları da kart görünümünde olsun. */
    EditText boxed(EditText e) {
        e.setBackground(round(th.card, dp(16))); e.setPadding(dp(16), dp(13), dp(16), dp(13));
        e.setLayoutParams(margins(-1, -2, 0, 5, 0, 5));
        return e;
    }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
