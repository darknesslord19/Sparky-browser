package com.darkness.sparkytv;

import java.util.*;

public class ResumeTest {
    static int count;
    static void check(boolean ok, String what) { count++; if (!ok) throw new AssertionError(what); }
    public static void main(String[] args) {
        long film = 90 * 60_000;
        check(Resume.decide(10_000, film) == Resume.Action.KEEP, "baş");
        check(Resume.decide(0, film) == Resume.Action.KEEP, "sıfır eski kaydı silmez");
        check(Resume.decide(31_000, film) == Resume.Action.SAVE, "kayıt");
        check(Resume.decide(film - 59_000, film) == Resume.Action.FORGET, "son dakika");
        check(Resume.decide(film / 100 * 96, film) == Resume.Action.FORGET, "jenerik");
        check(Resume.decide(film, film) == Resume.Action.FORGET, "bitti");
        check(Resume.decide(60_000, 100_000) == Resume.Action.KEEP, "kısa video");
        check(Resume.decide(60_000, -1) == Resume.Action.KEEP, "süre yok");
        List<String> all = new ArrayList<>();
        all = Resume.put(all, "http://a/1.mp4", 40_000, film);
        all = Resume.put(all, "http://a/2 x.mp4", 50_000, film);
        check(Resume.find(all, "http://a/1.mp4") == 40_000, "bul");
        check(Resume.find(all, "http://a/2 x.mp4") == 50_000, "boşluklu adres");
        all = Resume.put(all, "http://a/1.mp4", 70_000, film);
        check(all.size() == 2 && Resume.find(all, "http://a/1.mp4") == 70_000, "güncelle");
        check(Resume.find(Resume.remove(all, "http://a/1.mp4"), "http://a/1.mp4") == 0, "sil");
        check(Resume.find(Arrays.asList("bozuk", "x y http://b"), "http://b") == 0, "bozuk kayıt");
        for (int i = 0; i < 250; i++) all = Resume.put(all, "http://c/" + i, 40_000, film);
        check(all.size() == 200 && Resume.find(all, "http://c/249") > 0 && Resume.find(all, "http://c/0") == 0, "sınır");
        System.out.println("Tamam: " + count + " devam etme kontrolü");
    }
}
