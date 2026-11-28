package com.darkness.sparkybrowser;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import org.json.JSONObject;
import java.io.File;

/** Tarayıcı ikonu: galeriden seçilen resim ya da renksiz simge. */
final class Avatar {
    /** Renksiz simge seti: a* uygulama tarzı, b* konu simgeleri. */
    static final String[] ICONS = {"a4", "a1", "a2", "a3", "a5", "a6", "b1", "b2", "b3", "b4", "b5", "b6", "b7", "b8", "b9", "b10", "b11", "b12", "b13", "b14", "b15", "b16", "b17", "b18", "b19", "b20", "b21", "b22", "b23", "b24"};
    private static final int[] DRAWABLES = {R.drawable.av_a4,
        R.drawable.av_a1,
        R.drawable.av_a2,
        R.drawable.av_a3,
        R.drawable.av_a5,
        R.drawable.av_a6,
        R.drawable.av_b1,
        R.drawable.av_b2,
        R.drawable.av_b3,
        R.drawable.av_b4,
        R.drawable.av_b5,
        R.drawable.av_b6,
        R.drawable.av_b7,
        R.drawable.av_b8,
        R.drawable.av_b9,
        R.drawable.av_b10,
        R.drawable.av_b11,
        R.drawable.av_b12,
        R.drawable.av_b13,
        R.drawable.av_b14,
        R.drawable.av_b15,
        R.drawable.av_b16,
        R.drawable.av_b17,
        R.drawable.av_b18,
        R.drawable.av_b19,
        R.drawable.av_b20,
        R.drawable.av_b21,
        R.drawable.av_b22,
        R.drawable.av_b23,
        R.drawable.av_b24};
    static final int BLACK = 0xFF111113;
    /** Siyah, beyaz, gri, antrasit. */
    static final int[] COLORS = {BLACK, 0xFFFFFFFF, 0xFFE4E4E7, 0xFF3F3F46};

    static int drawable(String id) {
        for (int i = 0; i < ICONS.length; i++) if (ICONS[i].equals(id)) return DRAWABLES[i];
        return 0;
    }
    /** Eski emojili tarayıcılar varsayılan simgeye geçer. */
    static String iconOf(JSONObject b) {
        String id = b.optString("avatar");
        return drawable(id) != 0 ? id : b.optString("id").equals("main") ? "a4" : "b1";
    }
    static int colorOf(JSONObject b) {
        int c = b.optInt("color", BLACK);
        if (drawable(b.optString("avatar")) != 0) for (int x : COLORS) if (x == c) return c;
        return BLACK;
    }
    static int ink(int background) { return Color.luminance(background) > 0.5f ? BLACK : 0xFFFFFFFF; }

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
        int background = colorOf(b);
        canvas.drawColor(background);
        String id = iconOf(b);
        Drawable art = c.getDrawable(drawable(id)).mutate();
        art.setTint(ink(background));
        int side = Math.round(size * (id.startsWith("a") ? 0.74f : 0.56f)), from = (size - side) / 2;
        art.setBounds(from, from, from + side, from + side);
        art.draw(canvas);
        return out;
    }
    static Bitmap rounded(Context c, JSONObject b, int size) {
        Bitmap src = square(c, b, size), out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(0, 0, size, size, size * 0.3f, size * 0.3f, p);
        return out;
    }
}
