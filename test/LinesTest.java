package com.darkness.sparkylink;

import java.util.*;

public class LinesTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    public static void run() {
        List<Lines.Link> l = Lines.parse("Mahalle | https://a.test/m.m3u8\n\nhttps://a.test/hafta%20sonu.m3u?x=1\nBahçe kamerası\nrtsp://cam.test/1\nsadece not\n");
        check(l.size() == 3, "link sayısı");
        check(l.get(0).name.equals("Mahalle") && l.get(0).url.endsWith("m.m3u8"), "adlı satır");
        check(l.get(1).name.equals("hafta sonu.m3u"), "adsız satır " + l.get(1).name);
        check(l.get(2).name.equals("Bahçe kamerası"), "üst satırdaki ad");
        check(Lines.tag(l.get(0).url).equals("M3U8") && Lines.tag(l.get(1).url).equals("M3U"), "etiket");
    }
}
