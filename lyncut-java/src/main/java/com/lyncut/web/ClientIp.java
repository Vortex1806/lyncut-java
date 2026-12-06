package com.lyncut.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.HexFormat;

public final class ClientIp {

    private ClientIp() {}

    /**
     * Equivalent of Express "trust proxy = 1": exactly one trusted proxy hop (Caddy,
     * or any single reverse proxy) in front of us, so the client is the LAST X-Forwarded-For entry.
     */
    public static String of(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] parts = forwarded.split(",");
            return parts[parts.length - 1].trim();
        }
        return request.getRemoteAddr();
    }

    /**
     * Rate-limit key for an address. IPv6 clients are collapsed to their /56 so a single
     * client cannot get a fresh allowance per request by varying the low bits.
     */
    public static String rateLimitKey(String ip) {
        if (ip == null || !ip.contains(":")) {
            return ip == null ? "unknown" : ip;
        }
        try {
            if (InetAddress.getByName(ip) instanceof Inet6Address v6) {
                byte[] prefix = Arrays.copyOf(v6.getAddress(), 7); // 7 bytes = 56 bits
                return "v6:" + HexFormat.of().formatHex(prefix);
            }
        } catch (Exception ignored) {
            // fall through to the raw value
        }
        return ip;
    }
}
