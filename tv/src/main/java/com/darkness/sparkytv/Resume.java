package com.darkness.sparkytv;

import java.util.ArrayList;
import java.util.List;

/** Kaldığı yerden devam kuralları. Kayıt biçimi: "konum süre adres", en yeni başta. */
final class Resume {
    enum Action { SAVE, FORGET, KEEP }
    private static final long MIN_LENGTH = 120_000, MIN_POSITION = 30_000, END_MARGIN = 60_000;
    private static final int LIMIT = 200;

    /** Kısa videolar ve süresi bilinmeyenler kaydedilmez; sona gelinen kayıt silinir. */
    static Action decide(long position, long duration) {
        if (duration < MIN_LENGTH) return Action.KEEP;
        if (duration - position < END_MARGIN || position >= duration / 100 * 95) return Action.FORGET;
        return position > MIN_POSITION ? Action.SAVE : Action.KEEP;
    }
    static List<String> remove(List<String> all, String url) {
        List<String> out = new ArrayList<>();
        for (String entry : all) {
            String[] part = entry.split(" ", 3);
            if (part.length == 3 && !part[2].equals(url)) out.add(entry);
        }
        return out;
    }
    static List<String> put(List<String> all, String url, long position, long duration) {
        List<String> out = remove(all, url);
        out.add(0, position + " " + duration + " " + url);
        while (out.size() > LIMIT) out.remove(out.size() - 1);
        return out;
    }
    /** Kayıt yoksa 0. */
    static long find(List<String> all, String url) {
        for (String entry : all) {
            String[] part = entry.split(" ", 3);
            if (part.length != 3 || !part[2].equals(url)) continue;
            try { return Math.max(0, Long.parseLong(part[0])); }
            catch (NumberFormatException e) { return 0; }
        }
        return 0;
    }
}
