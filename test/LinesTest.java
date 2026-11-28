package com.darkness.sparkylink;

import java.util.*;

public class LinesTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    public static void run() {
        List<Lines.Link> l = Lines.parse("Mahalle | https://a.test/m.m3u8\n\nhttps://a.test/hafta%20sonu.m3u?x=1\nBahçe kamerası\nrtsp://cam.test/1\nsadece not\n");
        check(l.size() == 3, "link sayısı");
        check(l.get(0).name.equals("Mahalle") && l.get(0).url.endsWith("m.m3u8"), "adlı satır");
        check(l.get(1).name.isEmpty(), "adsız satır " + l.get(1).name);
        List<Lines.Link> two = Lines.parse("https://a.test/x\nhttps://a.test/y");
        check(Lines.assign(two, "", Arrays.asList("Film 4", "Haber"), 2).equals(Arrays.asList("Film 5", "Film 6")), "film numarası");
        check(Lines.assign(two, "", Collections.emptyList(), 9).equals(Arrays.asList("Film 10", "Film 11")), "silinen numara tekrar kullanılmaz");
        check(Lines.assign(two, "Dizi", Arrays.asList("Dizi 1"), 7).equals(Arrays.asList("Dizi 2", "Dizi 3")), "yazılan ad numaralanır");
        check(Lines.assign(two.subList(0, 1), "Akşam Filmi", Collections.emptyList(), 0).equals(Arrays.asList("Akşam Filmi")), "tek ad");
        check(Lines.assign(l, "", Collections.emptyList(), 0).equals(Arrays.asList("Mahalle", "Film 1", "Bahçe kamerası")), "satır adı korunur");
        check(l.get(2).name.equals("Bahçe kamerası"), "üst satırdaki ad");
        check(Lines.tag(l.get(0).url).equals("M3U8") && Lines.tag(l.get(1).url).equals("M3U"), "etiket");
    }
}
