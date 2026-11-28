package com.darkness.sparkybrowser;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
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
        e.setTextColor(th.text); e.setHintTextColor(th.dim); return e;
    }
    static final int PLAIN = InputType.TYPE_CLASS_TEXT;
    static final int SECRET = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    LinearLayout form(View... views) {
        LinearLayout l = column(); l.setPadding(dp(22), dp(10), dp(22), dp(6));
        for (View v : views) l.addView(v);
        return l;
    }
    android.app.AlertDialog.Builder ask() {
        return new android.app.AlertDialog.Builder(this, th.dark ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert);
    }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
