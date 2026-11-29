package com.darkness.sparkybrowser;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Tarayıcı listesi, ayarlar, yer imleri ve geçmiş. */
final class Store {
    private final SharedPreferences p;
    Store(Context c) {
        p = c.getSharedPreferences("sparky", Context.MODE_PRIVATE);
        if (browsers().length() == 0) save("browsers", new JSONArray().put(newBrowser("main", "Sparky", "a4", Avatar.BLACK)));
    }
    static JSONObject newBrowser(String id, String name, String avatar, int color) {
        return obj("id", id, "name", name, "avatar", avatar, "color", color);
    }
    static String newId() { return "b" + UUID.randomUUID().toString().replace("-", ""); }
    static JSONObject obj(Object... kv) {
        JSONObject o = new JSONObject();
        try { for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]); }
        catch (JSONException e) { throw new IllegalStateException(e); }
        return o;
    }
    static void set(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    JSONArray list(String key) {
        try { return new JSONArray(p.getString(key, "[]")); } catch (JSONException e) { return new JSONArray(); }
    }
    void save(String key, JSONArray a) { p.edit().putString(key, a.toString()).apply(); }
    JSONArray browsers() { return list("browsers"); }
    String activeId() { return p.getString("active", "main"); }
    void setActive(String id) { p.edit().putString("active", id).commit(); }
    JSONObject browser(String id) {
        JSONArray a = browsers();
        for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return a.optJSONObject(i);
        return null;
    }
    void putBrowser(JSONObject b) {
        JSONArray a = browsers(), out = new JSONArray();
        boolean found = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o.optString("id").equals(b.optString("id"))) { out.put(b); found = true; } else out.put(o);
        }
        if (!found) out.put(b);
        save("browsers", out);
    }
    void removeBrowser(String id) {
        JSONArray a = browsers(), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!id.equals(a.optJSONObject(i).optString("id"))) out.put(a.opt(i));
        save("browsers", out);
        SharedPreferences.Editor e = p.edit();
        for (String k : new String[]{"bm_", "hist_", "tabs_", "dial_", "dl_", "off_", "closed_", "links_", "cats_", "film_"}) e.remove(k + id);
        e.apply();
    }
    boolean has(String k) { return p.contains(k); }
    boolean flag(String k, boolean def) { return p.getBoolean(k, def); }
    void setFlag(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    String text(String k, String def) { return p.getString(k, def); }
    void setText(String k, String v) { p.edit().putString(k, v).apply(); }

    static String hash(String pass, String salt) {
        try {
            PBEKeySpec s = new PBEKeySpec(pass.toCharArray(), Base64.decode(salt, Base64.NO_WRAP), 60000, 256);
            return Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(s).getEncoded(), Base64.NO_WRAP);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    static void setPass(JSONObject b, String pass, String hint) {
        byte[] s = new byte[16];
        new SecureRandom().nextBytes(s);
        String salt = Base64.encodeToString(s, Base64.NO_WRAP);
        set(b, "salt", salt); set(b, "pass", hash(pass, salt)); set(b, "hint", hint);
    }
    static boolean checkPass(JSONObject b, String pass) {
        return MessageDigest.isEqual(hash(pass, b.optString("salt")).getBytes(), b.optString("pass").getBytes());
    }
}
