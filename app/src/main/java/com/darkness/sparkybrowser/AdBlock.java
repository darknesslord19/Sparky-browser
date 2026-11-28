package com.darkness.sparkybrowser;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Temel reklam/izleyici alan adı engelleme (bize ait küçük liste). */
final class AdBlock {
    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagservices.com", "adservice.google.com", "adnxs.com", "adsrvr.org", "taboola.com",
        "outbrain.com", "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com", "openx.net",
        "popads.net", "popcash.net", "propellerads.com", "adsterra.com", "exoclick.com", "scorecardresearch.com",
        "amazon-adsystem.com", "moatads.com", "adform.net", "smartadserver.com", "mgid.com",
        "hotjar.com", "quantserve.com", "zedo.com", "juicyads.com", "trafficjunky.net"));
    static boolean blocked(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(java.util.Locale.ROOT);
        while (true) {
            if (HOSTS.contains(h)) return true;
            int i = h.indexOf('.');
            if (i < 0) return false;
            h = h.substring(i + 1);
        }
    }
}
