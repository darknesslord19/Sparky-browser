package com.darkness.sparkybrowser;

public class TitlesTest {
    static int count;
    static void is(String raw, String text, String year) {
        Titles.Query q = Titles.clean(raw);
        count++;
        if (!q.text.equals(text) || !q.year.equals(year)) throw new AssertionError(raw + " -> [" + q.text + "] [" + q.year + "]");
    }
    static void pick(String raw, int expected, String... rows) {
        String[] t = new String[rows.length], o = new String[rows.length], y = new String[rows.length];
        for (int i = 0; i < rows.length; i++) { String[] p = rows[i].split(";", -1); t[i] = p[0]; o[i] = p[1]; y[i] = p[2]; }
        count++;
        int got = Titles.pick(Titles.clean(raw), t, o, y);
        if (got != expected) throw new AssertionError(raw + " -> " + got);
    }
    public static void main(String[] args) {
        is("Kötü Ruh: Cehennem Ateşi izle (2026)", "Kötü Ruh: Cehennem Ateşi", "2026");
        is("Last Stream HD Film izle (2026)", "Last Stream", "2026");
        is("Gece Vardiyası (2025) Türkçe Dublaj İzle | Örnek Site", "Gece Vardiyası", "2025");
        is("Yeşil Vadi Full HD İZLE", "Yeşil Vadi", "");
        is("Yeşil Vadi filmi izle", "Yeşil Vadi", "");
        is("Liman Sokağı 2. Sezon 5. Bölüm izle", "Liman Sokağı", "");
        is("Full Metal Jacket", "Full Metal Jacket", "");
        is("The Full Monty", "The Full Monty", "");
        is("Blade Runner 2049", "Blade Runner 2049", "");
        is("1917", "1917", "");
        is("Mor Gökyüzü 2024", "Mor Gökyüzü", "2024");
        is("Son Yayın • ses", "Son Yayın", "");
        is("Film 3", "", "");
        is("Hdden Düşen Adam", "Hdden Düşen Adam", "");
        pick("Son Yayın izle (2026)", 1, "Son Yayın;Last;1999", "Son Yayın;Last;2026");
        pick("Last Stream (2026)", 0, "Son Yayın;Last Stream;2026");
        pick("Last Stream (2026)", -1, "Bambaşka;Other;2026", "Last Stream;Last Stream;2001");
        pick("Last Stream (2026)", 0, "Last Stream;Last Stream;2025");
        pick("Yeşil Vadi", 1, "Yeşil Vadinin Sırrı;X;2020", "YEŞİL VADİ;X;2024");
        pick("Yeşil Vadi", -1, "Yeşil Vadinin Sırrı;X;2020");
        pick("Film 1", -1, "Film 1;Film 1;2020");
        System.out.println(count + " ad kontrolü geçti");
    }
}
