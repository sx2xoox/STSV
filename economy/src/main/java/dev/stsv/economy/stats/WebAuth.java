package dev.stsv.economy.stats;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * The admin web page's door (관리자 성적): the token (from ?token= or the login cookie, compared in constant time) and a
 * per-address rate limit (requests per minute, failed tokens per ten minutes). Pure except for the clock passed in.
 */
public final class WebAuth {

    public static final String COOKIE = "stsv_admin";
    /** Requests per address per minute. */
    public static final int PER_MINUTE = 60;
    /** Wrong tokens per address per ten minutes, then that address is refused for the rest of the window. */
    public static final int FAILS = 10;

    private final String token;
    private final Map<String, long[]> hits = new HashMap<>();    // [window start, count]
    private final Map<String, long[]> fails = new HashMap<>();

    public WebAuth(String token) {
        this.token = token;
    }

    /** A new random token: 24 bytes, URL-safe base64 (32 characters). */
    public static String newToken() {
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** The token given with a request: ?token=, else the cookie; null when neither. */
    public static String given(String rawQuery, String cookieHeader) {
        String q = param(rawQuery, "token");
        if (q != null && !q.isEmpty()) return q;
        if (cookieHeader == null) return null;
        for (String part : cookieHeader.split(";")) {
            String p = part.trim();
            if (p.startsWith(COOKIE + "=")) return p.substring(COOKIE.length() + 1);
        }
        return null;
    }

    public static String param(String rawQuery, String name) {
        if (rawQuery == null) return null;
        for (String kv : rawQuery.split("&")) {
            int eq = kv.indexOf('=');
            String k = eq < 0 ? kv : kv.substring(0, eq);
            if (k.equals(name)) return eq < 0 ? "" : URLDecoder.decode(kv.substring(eq + 1), StandardCharsets.UTF_8);
        }
        return null;
    }

    /** Is this the token? Constant time; an empty or missing token never passes. */
    public boolean ok(String given) {
        if (token == null || token.isEmpty() || given == null || given.isEmpty()) return false;
        return MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
    }

    /** Counts a request from an address; false = too many (refuse with 429). */
    public synchronized boolean allow(String address, long now) {
        long[] f = fails.get(address);
        if (f != null && now - f[0] < 600_000 && f[1] >= FAILS) return false;
        long[] h = hits.computeIfAbsent(address, k -> new long[]{now, 0});
        if (now - h[0] >= 60_000) {
            h[0] = now;
            h[1] = 0;
        }
        if (hits.size() > 10_000) prune(now);
        return ++h[1] <= PER_MINUTE;
    }

    /** A wrong token from an address. */
    public synchronized void failed(String address, long now) {
        long[] f = fails.computeIfAbsent(address, k -> new long[]{now, 0});
        if (now - f[0] >= 600_000) {
            f[0] = now;
            f[1] = 0;
        }
        f[1]++;
    }

    private void prune(long now) {
        hits.values().removeIf(h -> now - h[0] >= 60_000);
        fails.values().removeIf(f -> now - f[0] >= 600_000);
    }
}
