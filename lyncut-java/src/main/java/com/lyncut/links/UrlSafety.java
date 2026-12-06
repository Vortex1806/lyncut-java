package com.lyncut.links;

import com.lyncut.config.LyncutProperties;
import com.lyncut.shared.ValidationException;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Validates user-submitted destination URLs: protocol allowlist, no embedded credentials,
 * and (SSRF / open-redirect hardening) every resolved address must be public unicast.
 */
@Component
public class UrlSafety {

    private static final int MAX_URL_LENGTH = 2048;

    private final boolean blockPrivateAddresses;

    @Autowired
    public UrlSafety(LyncutProperties props) {
        this(props.blockPrivateAddresses());
    }

    public UrlSafety(boolean blockPrivateAddresses) {
        this.blockPrivateAddresses = blockPrivateAddresses;
    }

    public URI validate(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_URL_LENGTH) {
            throw reject("URL must be between 1 and 2048 characters.");
        }

        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            throw reject("Invalid URL");
        }

        String scheme = uri.getScheme();
        if (scheme == null) {
            throw reject("Invalid URL");
        }
        if (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https")) {
            throw reject("Only HTTP and HTTPS are allowed");
        }

        String host = uri.getHost();
        if (host == null || host.isEmpty()) {
            throw reject("URL must have a hostname");
        }

        // http://paypal.com@evil.example reads as PayPal to a hurried human.
        if (uri.getRawUserInfo() != null) {
            throw reject("URLs containing credentials are not allowed");
        }

        if (!blockPrivateAddresses) {
            return uri;
        }

        // IP literals (including ::ffff:127.0.0.1 and numeric forms) resolve without DNS,
        // so one code path covers literals and hostnames.
        String bare = host.replaceAll("^\\[|\\]$", "");
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(bare);
        } catch (UnknownHostException e) {
            throw reject("Destination hostname could not be resolved.");
        }
        if (addresses.length == 0) {
            throw reject("Destination hostname has no IP addresses.");
        }
        for (InetAddress address : addresses) {
            if (!isPublicUnicast(address)) {
                throw reject("Private or restricted destination addresses are not allowed");
            }
        }
        return uri;
    }

    /** What gets stored and redirected to: ASCII form, with "/" for a bare origin (like WHATWG URL). */
    public static String normalize(URI uri) {
        String text = uri.toASCIIString();
        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) {
            // Insert "/" right after the authority (before any ?query or #fragment).
            int end = text.indexOf("://") + 3;
            while (end < text.length() && "/?#".indexOf(text.charAt(end)) < 0) {
                end++;
            }
            text = text.substring(0, end) + "/" + text.substring(end);
        }
        return text;
    }

    /**
     * Rejects loopback, private, link-local, CGNAT, multicast, reserved/documentation and
     * transition ranges. IPv4-mapped IPv6 arrives here as an IPv4 address already.
     */
    static boolean isPublicUnicast(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }

        byte[] b = address.getAddress();

        if (b.length == 4) {
            int b0 = b[0] & 0xff;
            int b1 = b[1] & 0xff;
            int b2 = b[2] & 0xff;
            if (b0 == 0) return false;                                   // 0.0.0.0/8
            if (b0 == 100 && (b1 & 0xc0) == 64) return false;            // 100.64.0.0/10 carrier-grade NAT
            if (b0 == 192 && b1 == 0 && b2 == 0) return false;           // 192.0.0.0/24
            if (b0 == 192 && b1 == 0 && b2 == 2) return false;           // 192.0.2.0/24 documentation
            if (b0 == 192 && b1 == 88 && b2 == 99) return false;         // 6to4 relay
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return false;       // 198.18.0.0/15 benchmarking
            if (b0 == 198 && b1 == 51 && b2 == 100) return false;        // documentation
            if (b0 == 203 && b1 == 0 && b2 == 113) return false;         // documentation
            return b0 < 240;                                             // 240.0.0.0/4 reserved + broadcast
        }

        int b0 = b[0] & 0xff;
        int b1 = b[1] & 0xff;
        int b2 = b[2] & 0xff;
        int b3 = b[3] & 0xff;
        if ((b0 & 0xfe) == 0xfc) return false;                            // fc00::/7 unique local
        if (b0 == 0x20 && b1 == 0x01 && b2 == 0x0d && b3 == 0xb8) return false; // 2001:db8::/32 documentation
        if (b0 == 0x20 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) return false; // 2001::/32 Teredo
        if (b0 == 0x20 && b1 == 0x02) return false;                       // 2002::/16 6to4
        if (b0 == 0x00 && b1 == 0x64 && b2 == 0xff && b3 == 0x9b) return false; // 64:ff9b::/96 NAT64
        return true;
    }

    private static ValidationException reject(String message) {
        return new ValidationException(message);
    }
}
