package com.darkness.sparkybrowser;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;

/** Her tarayıcının kendi renk teması. */
final class Theme {
    static final int ACCENT = 0xFF0AA9E8;
    static final int[] PRESETS = {0xFFF1CAFA, 0xFFC8E0BD, 0xFFE6EABF, 0xFFD6BCC8, 0xFFE8D2F9,
        0xFF21101E, 0xFF212304, 0xFF2E2011, 0xFF214F12, 0xFF164A31};
    final boolean dark;
    final int bg, card, text, dim, line;
    private Theme(int bg, int card, boolean dark) {
        this.bg = bg; this.card = card; this.dark = dark;
        text = dark ? 0xFFF2F3F5 : 0xFF1C1E22;
        dim = dark ? 0xFFB0B4BC : 0xFF777C85;
        line = dark ? 0x22FFFFFF : 0x14000000;
    }
    private static int mix(int a, int b, float f) {
        return Color.rgb(Math.round(Color.red(a) * (1 - f) + Color.red(b) * f),
            Math.round(Color.green(a) * (1 - f) + Color.green(b) * f), Math.round(Color.blue(a) * (1 - f) + Color.blue(b) * f));
    }
    /** value: "system", "light", "dark" veya "#RRGGBB". */
    static Theme of(Context c, String value) {
        if (value.startsWith("#")) {
            try {
                int bg = Color.parseColor(value) | 0xFF000000;
                boolean dark = Color.luminance(bg) < 0.35f;
                return new Theme(bg, mix(bg, Color.WHITE, dark ? 0.09f : 0.5f), dark);
            } catch (IllegalArgumentException ignored) { value = "system"; }
        }
        boolean night = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean dark = value.equals("dark") || (value.equals("system") && night);
        return dark ? new Theme(0xFF121316, 0xFF1E2025, true) : new Theme(0xFFFFFFFF, 0xFFF5F9FD, false);
    }
}
