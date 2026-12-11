package pl.srm.biuroapi.auth.service;

import java.util.Locale;

/** Stores only a short, approximate browser/platform label; never persist the full User-Agent. */
final class ClientBrowser {
    private ClientBrowser() {}

    static String label(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) return null;
        String ua = userAgent.toLowerCase(Locale.ROOT);
        String browser;
        if (ua.contains("edg/") || ua.contains("edga/") || ua.contains("edgios/")) browser = "Microsoft Edge";
        else if (ua.contains("opr/") || ua.contains("opera")) browser = "Opera";
        else if (ua.contains("samsungbrowser/")) browser = "Samsung Internet";
        else if (ua.contains("firefox/") || ua.contains("fxios/")) browser = "Firefox";
        else if (ua.contains("crios/")) browser = "Chrome";
        else if (ua.contains("chrome/")) browser = "Chromium";
        else if (ua.contains("safari/")) browser = "Safari";
        else browser = "Inna przeglądarka";

        String platform;
        if (ua.contains("iphone")) platform = "iPhone";
        else if (ua.contains("ipad")) platform = "iPad";
        else if (ua.contains("android")) platform = "Android";
        else if (ua.contains("windows")) platform = "Windows";
        else if (ua.contains("mac os") || ua.contains("macintosh")) platform = "macOS";
        else if (ua.contains("linux")) platform = "Linux";
        else platform = null;

        return platform == null ? browser : browser + " · " + platform;
    }
}
