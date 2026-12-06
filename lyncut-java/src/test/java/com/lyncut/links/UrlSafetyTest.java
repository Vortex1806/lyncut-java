package com.lyncut.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lyncut.shared.ValidationException;
import java.net.URI;
import org.junit.jupiter.api.Test;

/**
 * The highest-value tests in the project: a regression here is a vulnerability, not a bug.
 * Public IP literals are used instead of hostnames so no test depends on DNS.
 */
class UrlSafetyTest {

    private final UrlSafety safety = new UrlSafety(true);

    private void assertRejected(String url) {
        assertThatThrownBy(() -> safety.validate(url)).as(url).isInstanceOf(ValidationException.class);
    }

    @Test
    void acceptsHttpAndHttpsToPublicAddresses() {
        assertThat(safety.validate("https://8.8.8.8/a/b?c=d#e")).isInstanceOf(URI.class);
        assertThat(safety.validate("http://1.1.1.1")).isInstanceOf(URI.class);
        assertThat(safety.validate("https://[2606:4700:4700::1111]/")).isInstanceOf(URI.class);
    }

    @Test
    void preservesPathQueryAndFragment() {
        URI uri = safety.validate("https://8.8.8.8/a/b?c=d#e");
        assertThat(uri.getRawPath()).isEqualTo("/a/b");
        assertThat(uri.getRawQuery()).isEqualTo("c=d");
        assertThat(uri.getRawFragment()).isEqualTo("e");
    }

    @Test
    void normalizeAddsASlashToABareOrigin() {
        assertThat(UrlSafety.normalize(safety.validate("http://1.1.1.1"))).isEqualTo("http://1.1.1.1/");
        assertThat(UrlSafety.normalize(safety.validate("http://1.1.1.1?x=1"))).isEqualTo("http://1.1.1.1/?x=1");
        assertThat(UrlSafety.normalize(safety.validate("https://8.8.8.8/a"))).isEqualTo("https://8.8.8.8/a");
    }

    @Test
    void rejectsNonHttpSchemes() {
        assertRejected("javascript:alert(1)");
        assertRejected("data:text/html,<script>alert(1)</script>");
        assertRejected("file:///etc/passwd");
        assertRejected("ftp://example.com");
        assertRejected("vbscript:msgbox(1)");
    }

    @Test
    void rejectsMalformedInput() {
        assertRejected("not-a-url");
        assertRejected("");
        assertRejected("https://");
    }

    @Test
    void rejectsUrlsCarryingCredentials() {
        assertRejected("http://user:pass@example.com");
        assertRejected("https://admin@example.com");
    }

    @Test
    void rejectsAnOverLongUrl() {
        assertRejected("https://example.com/" + "x".repeat(2100));
    }

    @Test
    void rejectsLoopbackPrivateAndLinkLocalAddresses() {
        assertRejected("http://127.0.0.1/");
        assertRejected("http://localhost/");
        assertRejected("http://10.0.0.1/");
        assertRejected("http://192.168.1.1/");
        assertRejected("http://172.16.0.1/");
        assertRejected("http://169.254.169.254/latest/meta-data/"); // cloud metadata: the canonical SSRF target
        assertRejected("http://0.0.0.0/");
        assertRejected("http://100.64.0.1/");                       // carrier-grade NAT
    }

    @Test
    void rejectsIpv6LoopbackAndItsIpv4MappedForm() {
        assertRejected("http://[::1]/");
        assertRejected("http://[::ffff:127.0.0.1]/"); // loopback wearing an IPv6 costume
        assertRejected("http://[fc00::1]/");
    }

    @Test
    void theBypassFlagSkipsTheAddressChecksButNotTheSchemeChecks() {
        UrlSafety dev = new UrlSafety(false);
        assertThat(dev.validate("http://127.0.0.1:8080/x")).isInstanceOf(URI.class);
        assertThatThrownBy(() -> dev.validate("javascript:alert(1)")).isInstanceOf(ValidationException.class);
    }
}
