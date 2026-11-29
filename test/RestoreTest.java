package com.darkness.sparkybrowser;

import java.util.*;

public class RestoreTest {
    static int count;
    static void check(boolean ok, String what) { count++; if (!ok) throw new AssertionError(what); }
    public static void main(String[] args) {
        Set<String> present = new HashSet<>(Collections.singletonList("http://a/1"));
        List<Integer> got = Restore.pick(Arrays.asList("http://a/1", "http://a/2", "bozuk", "http://a/2", "rtsp://k/1", "file:///x"), present, 10);
        check(got.equals(Arrays.asList(1, 4)), "mevcut, tekrar ve geçersiz atlanır");
        check(present.size() == 3, "eklenenler yazılır");
        check(Restore.pick(Arrays.asList("http://b/1", "http://b/2"), new HashSet<>(), 1).equals(Arrays.asList(0)), "sınır");
        check(Restore.pick(Arrays.asList("http://b/1"), new HashSet<>(), 0).isEmpty(), "yer yok");
        check(Restore.pick(Arrays.asList("http://b/1"), new HashSet<>(), -3).isEmpty(), "eksi yer");
        List<String> c = new ArrayList<>(Arrays.asList("Film", "İzlenecek"));
        check(Restore.category(c, "film").equals("Film") && c.size() == 2, "harf farkı");
        check(Restore.category(c, "izlenecek").equals("İzlenecek"), "Türkçe i");
        check(Restore.category(c, " Anime ").equals("Anime") && c.size() == 3, "yeni");
        check(Restore.category(c, "  ").isEmpty() && c.size() == 3, "boş");
        System.out.println("Tamam: " + count + " geri yükleme kontrolü");
    }
}
