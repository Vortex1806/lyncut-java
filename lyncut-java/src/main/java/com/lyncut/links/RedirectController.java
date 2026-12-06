package com.lyncut.links;

import com.lyncut.analytics.VisitRecorder;
import com.lyncut.shared.AppException;
import com.lyncut.shared.NotFoundException;
import com.lyncut.shared.ValidationException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!worker")
public class RedirectController {

    private final LinkService links;
    private final VisitRecorder visits;

    private final String notFoundTemplate;
    private final String frontendUrl;

    public RedirectController(
            LinkService links, VisitRecorder visits, @Value("${lyncut.frontend-url:}") String frontendUrl) {
        this.links = links;
        this.visits = visits;
        this.frontendUrl = frontendUrl.trim().replaceAll("/+$", "");
        try {
            this.notFoundTemplate =
                    new ClassPathResource("link-not-found.html").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * A person who opens a dead short link in a browser gets a readable page with a way into the app;
     * API clients and anything that doesn't ask for HTML still get the {error, message} JSON.
     * Paused and unknown links look identical on purpose, so codes can't be probed.
     */
    @ExceptionHandler({NotFoundException.class, ValidationException.class})
    public ResponseEntity<?> linkUnavailable(AppException e, HttpServletRequest request) {
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        if (accept == null || !accept.contains("text/html")) {
            return ResponseEntity.status(e.statusCode()).body(Map.of("error", e.code(), "message", e.getMessage()));
        }

        String uri = request.getRequestURI();
        String code = uri.length() > 1 ? uri.substring(1) : "";
        if (code.length() > 40) {
            code = code.substring(0, 40) + "…";
        }

        String home = frontendUrl.isEmpty() ? "#" : frontendUrl;
        String cta = frontendUrl.isEmpty()
                ? ""
                : "<div class=\"cta\"><a class=\"btn primary\" href=\"" + escape(frontendUrl)
                        + "/signup\">Create your own short link</a><a class=\"btn ghost\" href=\""
                        + escape(frontendUrl) + "/login\">Sign in</a></div>";

        String html = notFoundTemplate
                .replace("{{CODE}}", escape(code))
                .replace("{{HOME_URL}}", escape(home))
                .replace("{{CTA}}", cta);

        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Robots-Tag", "noindex")
                .body(html);
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * 302, never 301: browsers cache a permanent redirect forever, which would hide repeat
     * visits from analytics and make disabling a link ineffective for anyone who already followed it.
     * Spring prefers the literal routes (/healthz, /readyz, /api/**) over this pattern.
     */
    @GetMapping("/{shortCode}")
    public ResponseEntity<Void> redirect(@PathVariable String shortCode) {
        ShortCodes.requireValidParam(shortCode);
        String target = links.getRedirectTarget(shortCode);

        visits.recordAsync(shortCode); // fire and forget: counting never costs the user a round trip

        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, target).build();
    }
}
