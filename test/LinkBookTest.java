package com.darkness.sparkybrowser;

import java.util.*;

public class LinkBookTest {
    static int count;
    static void check(boolean ok, String what) { count++; if (!ok) throw new AssertionError(what); }
    public static void main(String[] args) {
        check(LinkBook.validUrl("https://a.com/x.m3u8?t=1"), "https");
        check(LinkBook.validUrl("RTSP://192.168.1.5:554/s"), "rtsp");
        check(!LinkBook.validUrl("ftp://a.com/x"), "ftp");
        check(!LinkBook.validUrl("javascript:alert(1)"), "js");
        check(!LinkBook.validUrl("https://a.com/a b"), "space");
        check(!LinkBook.validUrl("https://"), "empty host");
        check(!LinkBook.validUrl("https://a/" + String.join("", Collections.nCopies(4000, "x"))), "too long");
        check(LinkBook.nextFilm(0, new ArrayList<>()) == 1, "first");
        check(LinkBook.nextFilm(5, Arrays.asList("Film 2")) == 6, "no reuse");
        check(LinkBook.nextFilm(1, Arrays.asList("Film 9", "Filmler", "Film x")) == 10, "highest");
        List<String> c = new ArrayList<>(Arrays.asList(LinkBook.DEFAULTS));
        check(LinkBook.find(c, "DİZİ") == 1, "turkish case");
        check(LinkBook.find(c, "çocuk") == 5, "turkish lower");
        check(LinkBook.find(c, "Müzik") == -1, "missing");
        check(!LinkBook.move(c, 0, -1) && !LinkBook.move(c, 6, 1), "edges");
        check(LinkBook.move(c, 0, 1) && c.get(0).equals("Dizi") && c.get(1).equals("Film"), "swap");
        check(LinkBook.order(c, "Dizi") == 0 && LinkBook.order(c, "") == Integer.MAX_VALUE, "order");
        check(LinkBook.format("https://a/b.m3u8?x=1").equals("M3U8"), "m3u8");
        check(LinkBook.format("https://a/p?u=b.m3u8").equals("M3U8"), "m3u8 query");
        check(LinkBook.format("https://a/b.MP4").equals("MP4"), "mp4");
        check(LinkBook.format("rtsp://a/b").equals("RTSP"), "rtsp format");
        check(LinkBook.format("https://a/live").equals("LINK"), "unknown");
        check(LinkBook.cut("  abc  ", 80).equals("abc"), "trim");
        check(LinkBook.cut("ab🎬cd", 3).equals("ab"), "surrogate");
        System.out.println(count + " kontrol geçti");
    }
}
