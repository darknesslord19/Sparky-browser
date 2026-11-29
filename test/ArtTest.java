package com.darkness.sparkytv;

public class ArtTest {
    static int count;
    static void check(boolean ok, String what) { count++; if (!ok) throw new AssertionError(what); }
    public static void main(String[] args) {
        String good = "https://image.tmdb.org/t/p/w342/aB3_x-9.jpg";
        check(Art.image(good).equals(good), "tmdb");
        check(Art.image("http://image.tmdb.org/t/p/w342/a.jpg").isEmpty(), "http");
        check(Art.image("https://image.tmdb.org.example.com/t/p/w342/a.jpg").isEmpty(), "benzer alan adı");
        check(Art.image("https://image.tmdb.org/t/p/w342/../a.jpg").isEmpty(), "yol");
        check(Art.image("file:///data/a.jpg").isEmpty(), "dosya");
        check(Art.year("2026").equals("2026") && Art.year("20x6").isEmpty(), "yıl");
        check(Art.score("7,4").equals("7,4") && Art.score("10,0").equals("10,0") && Art.score("123").isEmpty(), "puan");
        check(Art.kind("Dizi").equals("Dizi") && Art.kind("<b>").isEmpty(), "tür");
        check(Art.overview(" a\n\nb ").equals("a b"), "özet boşluk");
        check(Art.overview(new String(new char[900]).replace('\0', 'x')).length() == 600, "özet uzunluk");
        System.out.println("Tamam: " + count + " afiş kontrolü");
    }
}
