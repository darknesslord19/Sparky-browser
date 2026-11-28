package com.darkness.sparkybrowser;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import org.json.JSONObject;
import java.util.Collections;

/** Her tarayıcı için seçilen ad ve ikonla ana ekran simgesi. */
final class Shortcuts {
    private static ShortcutInfo info(Context c, JSONObject b) {
        String id = b.optString("id");
        Icon icon;
        if (Build.VERSION.SDK_INT >= 26) {
            // Uyarlanabilir ikon: görünür alan ortadaki bölüm, kenarlar arka planla dolar.
            int size = 432, inner = 300;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            Bitmap art = Avatar.square(c, b, inner);
            canvas.drawColor(b.optString("image").isEmpty() ? b.optInt("color", Theme.ACCENT) : art.getPixel(2, 2) | 0xFF000000);
            canvas.drawBitmap(art, (size - inner) / 2f, (size - inner) / 2f, null);
            icon = Icon.createWithAdaptiveBitmap(bmp);
        } else icon = Icon.createWithBitmap(Avatar.rounded(c, b, 192));
        Intent open = new Intent(c, Router.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse("sparky://browser/" + id));
        return new ShortcutInfo.Builder(c, "browser_" + id).setShortLabel(b.optString("name")).setIcon(icon).setIntent(open).build();
    }
    /** Açık sayfayı, ait olduğu tarayıcıda açılacak şekilde ana ekrana ekler. */
    static boolean pinPage(Context c, String browser, JSONObject b, String title, String url) {
        if (Build.VERSION.SDK_INT < 26) return false;
        ShortcutManager m = c.getSystemService(ShortcutManager.class);
        if (m == null || !m.isRequestPinShortcutSupported()) return false;
        Intent open = new Intent(c, Router.class).setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("sparky://browser/" + browser)).putExtra("link", url);
        String name = title == null || title.isEmpty() ? Uri.parse(url).getHost() : title;
        return m.requestPinShortcut(new ShortcutInfo.Builder(c, "page_" + browser + "_" + url.hashCode())
            .setShortLabel(name).setIcon(Icon.createWithBitmap(Avatar.rounded(c, b, 192))).setIntent(open).build(), null);
    }
    static boolean pin(Context c, JSONObject b) {
        if (Build.VERSION.SDK_INT < 26) {
            ShortcutInfo s = info(c, b);
            Intent old = new Intent("com.android.launcher.action.INSTALL_SHORTCUT")
                .putExtra(Intent.EXTRA_SHORTCUT_INTENT, s.getIntent())
                .putExtra(Intent.EXTRA_SHORTCUT_NAME, b.optString("name"))
                .putExtra(Intent.EXTRA_SHORTCUT_ICON, Avatar.rounded(c, b, 192));
            c.sendBroadcast(old);
            return true;
        }
        ShortcutManager m = c.getSystemService(ShortcutManager.class);
        if (m == null || !m.isRequestPinShortcutSupported()) return false;
        // Aynı kimlikle sabitlenmiş simge varsa ad ve ikonunu güncelle.
        m.updateShortcuts(Collections.singletonList(info(c, b)));
        return m.requestPinShortcut(info(c, b), null);
    }
    static void update(Context c, JSONObject b) {
        if (Build.VERSION.SDK_INT < 25) return;
        ShortcutManager m = c.getSystemService(ShortcutManager.class);
        if (m != null) m.updateShortcuts(Collections.singletonList(info(c, b)));
    }
    static void disable(Context c, String id) {
        if (Build.VERSION.SDK_INT < 25) return;
        ShortcutManager m = c.getSystemService(ShortcutManager.class);
        if (m != null) m.disableShortcuts(Collections.singletonList("browser_" + id), "Bu tarayıcı silindi");
    }
}
