package com.darkness.sparkybrowser;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

/** EasyList biçiminin desteklenen alt kümesi. Android'e bağlı değildir. */
final class Filters {
    final Set<String> always = new HashSet<>(), thirdParty = new HashSet<>(), allowed = new HashSet<>(), popup = new HashSet<>();
    /** alan adı → gizlenecek seçiciler */
    final Map<String, List<String>> hide = new HashMap<>();
    final Map<String, Set<String>> unhide = new HashMap<>();

    private static final Pattern NETWORK = Pattern.compile("^\\|\\|([a-z0-9.-]+\\.[a-z0-9-]+)\\^(\\$(third-party|3p|popup))?$");
    private static final Pattern ALLOW = Pattern.compile("^@@\\|\\|([a-z0-9.-]+\\.[a-z0-9-]+)(\\^|/|\\$|$).*");

    void read(BufferedReader in) throws IOException {
        String line;
        while ((line = in.readLine()) != null) add(line.trim());
    }
    void add(String line) {
        if (line.isEmpty() || line.charAt(0) == '!' || line.charAt(0) == '[') return;
        int cosmetic = line.indexOf("##"), exception = line.indexOf("#@#");
        if (exception >= 0) {
            String selector = line.substring(exception + 3);
            for (String d : line.substring(0, exception).split(",")) {
                if (d.isEmpty() || d.startsWith("~")) continue;
                unhide.computeIfAbsent(d, k -> new HashSet<>()).add(selector);
            }
            return;
        }
        if (cosmetic >= 0) {
            // Genel seçiciler sayfayı yavaşlattığı için yalnızca siteye özel olanlar alınır.
            if (cosmetic == 0) return;
            String domains = line.substring(0, cosmetic), selector = line.substring(cosmetic + 2);
            if (domains.indexOf('~') >= 0 || domains.indexOf('/') >= 0 || !safe(selector)) return;
            for (String d : domains.split(",")) hide.computeIfAbsent(d, k -> new ArrayList<>(2)).add(selector);
            return;
        }
        if (line.startsWith("@@")) {
            // Yalnızca belirli bir yola ait istisnalar tüm alan adını açmasın diye daraltılır.
            java.util.regex.Matcher m = ALLOW.matcher(line);
            if (m.matches() && (line.equals("@@||" + m.group(1) + "^") || line.equals("@@||" + m.group(1) + "^$document"))) allowed.add(m.group(1));
            return;
        }
        java.util.regex.Matcher m = NETWORK.matcher(line);
        if (m.matches()) (m.group(2) == null ? always : "popup".equals(m.group(3)) ? popup : thirdParty).add(m.group(1));
    }
    /** CSS'ten taşabilecek veya desteklenmeyen seçicileri reddeder. */
    static boolean safe(String s) {
        if (s.isEmpty() || s.length() > 300 || s.charAt(0) == '+' || s.charAt(0) == '^') return false;
        for (String bad : new String[]{"{", "}", "<", "/*", ":has-text", ":contains", ":-abp", ":matches-", ":xpath", ":upward", ":remove", ":style", "@"})
            if (s.contains(bad)) return false;
        return true;
    }
    /** Ana makine adı veya üst alanlarından biri kümede mi? */
    static boolean covers(Set<String> set, String host) {
        for (String h = host; ; ) {
            if (set.contains(h)) return true;
            int i = h.indexOf('.');
            if (i < 0) return false;
            h = h.substring(i + 1);
        }
    }
    /** Kayıtlı alan adının yaklaşık hali (ornek.com.tr gibi uzantılar dahil). */
    static String site(String host) {
        String[] p = host.split("\\.");
        if (p.length <= 2) return host;
        int keep = p[p.length - 1].length() == 2 && p[p.length - 2].matches("com|net|org|gov|edu|co|gen|k12|web|bel") ? 3 : 2;
        return String.join(".", Arrays.copyOfRange(p, p.length - keep, p.length));
    }
    boolean blocks(String host, String pageHost) {
        if (host == null || covers(allowed, host)) return false;
        if (covers(always, host)) return true;
        return pageHost != null && !site(host).equals(site(pageHost)) && covers(thirdParty, host);
    }
    /** Sayfaya özel gizleme seçicileri. */
    List<String> selectors(String host) {
        List<String> out = new ArrayList<>();
        Set<String> skip = new HashSet<>();
        for (String h = host; h.indexOf('.') >= 0; h = h.substring(h.indexOf('.') + 1)) {
            if (unhide.containsKey(h)) skip.addAll(unhide.get(h));
            if (hide.containsKey(h)) out.addAll(hide.get(h));
        }
        out.removeAll(skip);
        return out;
    }
}
