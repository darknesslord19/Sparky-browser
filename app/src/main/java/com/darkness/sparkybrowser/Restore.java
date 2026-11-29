package com.darkness.sparkybrowser;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Yedekten geri yüklemenin Android'den bağımsız kuralları. */
final class Restore {
    /**
     * Eklenecek kayıtların sıra numaraları. Geçersiz ve listede (veya dosyada) zaten olan
     * linkler atlanır, boş yer kadar kayıt alınır. present kümesine eklenenler yazılır.
     */
    static List<Integer> pick(List<String> urls, Set<String> present, int room) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < urls.size() && out.size() < room; i++)
            if (LinkBook.validUrl(urls.get(i)) && present.add(urls.get(i))) out.add(i);
        return out;
    }
    /**
     * Kategoriyi listede bulur, yoksa sona ekler ve listedeki yazımını döndürür.
     * Büyük/küçük harf farkı yeni kategori sayılmaz.
     */
    static String category(List<String> categories, String name) {
        name = LinkBook.cut(name, 40);
        if (name.isEmpty()) return "";
        int i = LinkBook.find(categories, name);
        if (i >= 0) return categories.get(i);
        categories.add(name);
        return name;
    }
}
