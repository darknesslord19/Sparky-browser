package com.darkness.sparkytv;

/** Telefondan gelen afiş bilgisinin denetimi. Görseller yalnızca TMDB'nin görsel sunucusundan alınır. */
final class Art {
    static String image(String url) {
        return url.matches("https://image\\.tmdb\\.org/t/p/w\\d{2,4}/[A-Za-z0-9_\\-]+\\.(jpg|jpeg|png|webp)") ? url : "";
    }
    static String year(String s) { return s.matches("(19|20)\\d\\d") ? s : ""; }
    static String score(String s) { return s.matches("(10|\\d)([.,]\\d)?") ? s : ""; }
    static String kind(String s) { return s.equals("Film") || s.equals("Dizi") ? s : ""; }
    static String overview(String s) {
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() <= 600) return s;
        return s.substring(0, Character.isHighSurrogate(s.charAt(599)) ? 599 : 600);
    }
}
