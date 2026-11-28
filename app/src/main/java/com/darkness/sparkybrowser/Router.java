package com.darkness.sparkybrowser;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** Görünmez giriş noktası: her tarayıcıyı kendi görevinde (ayrı kart) açar. */
public class Router extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Store store = new Store(this);
        Uri data = getIntent().getData();
        String id = "main", link = null;
        if (data != null && "sparky".equals(data.getScheme())) { id = data.getLastPathSegment(); link = getIntent().getStringExtra("link"); }
        else if (data != null && ("http".equals(data.getScheme()) || "https".equals(data.getScheme()))) {
            link = data.toString(); id = store.activeId();
        }
        if (store.browser(id) == null) id = "main";
        startActivity(intentFor(this, id, link));
        finish();
    }
    static Intent intentFor(android.content.Context c, String id, String link) {
        Intent i = new Intent(c, MainActivity.class).setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("sparky://browser/" + id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_NEW_TASK);
        if (link != null) i.putExtra("link", link);
        return i;
    }
}
