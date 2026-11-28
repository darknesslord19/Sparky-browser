package com.darkness.sparkybrowser;

import android.content.Context;
import android.graphics.*;
import org.json.JSONObject;
import java.io.File;

/** Tarayıcı ikonu: galeriden seçilen resim ya da renk üzerine emoji. */
final class Avatar {
    static final String[] EMOJI = {"⚡", "🦊", "🐱", "🐼", "🦁", "🐸", "🚀", "💼", "🎮", "🎬", "🎵", "⚽",
        "🛒", "📚", "🔥", "🌙", "💬", "🦸", "👾", "🤖", "💎", "🌍", "🍿", "🔒"};
    static final int[] COLORS = {0xFF0AA9E8, 0xFFFFB020, 0xFF34D399, 0xFFF472B6, 0xFF8B5CF6, 0xFFEF4444, 0xFFA69277, 0xFF1F2937};

    static File file(Context c, String name) { return new File(c.getFilesDir(), name); }

    /** Kare, tam dolu ikon; köşeleri gösteren taraf yuvarlar. */
    static Bitmap square(Context c, JSONObject b, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        String image = b.optString("image");
        if (!image.isEmpty()) {
            Bitmap src = BitmapFactory.decodeFile(file(c, image).getPath());
            if (src != null) {
                int s = Math.min(src.getWidth(), src.getHeight());
                int x = (src.getWidth() - s) / 2, y = (src.getHeight() - s) / 2;
                canvas.drawBitmap(src, new Rect(x, y, x + s, y + s), new Rect(0, 0, size, size), p);
                return out;
            }
        }
        canvas.drawColor(b.optInt("color", Theme.ACCENT));
        p.setTextAlign(Paint.Align.CENTER); p.setTextSize(size * 0.46f); p.setColor(Color.WHITE);
        Paint.FontMetrics m = p.getFontMetrics();
        canvas.drawText(b.optString("avatar", "⚡"), size / 2f, size / 2f - (m.ascent + m.descent) / 2, p);
        return out;
    }
    static Bitmap rounded(Context c, JSONObject b, int size) {
        Bitmap src = square(c, b, size), out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(0, 0, size, size, size * 0.24f, size * 0.24f, p);
        return out;
    }
}
