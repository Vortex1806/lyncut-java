package com.lyncut.links;

import com.lyncut.links.IdempotencyService.Outcome;
import com.lyncut.links.IdempotencyService.Proceed;
import com.lyncut.links.IdempotencyService.Replay;
import com.lyncut.links.LinkDtos.CreateLinkRequest;
import com.lyncut.links.LinkDtos.LinkResponse;
import com.lyncut.links.LinkDtos.LinksPage;
import com.lyncut.links.LinkDtos.SetActiveRequest;
import com.lyncut.links.LinkDtos.UpdateLinkRequest;
import com.lyncut.web.AuthInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Every route here sits behind AuthInterceptor + the per-user rate limiter (see WebConfig). */
@RestController
@RequestMapping("/api/links")
@Profile("!worker")
public class LinkController {

    private final LinkService links;
    private final IdempotencyService idempotency;

    public LinkController(LinkService links, IdempotencyService idempotency) {
        this.links = links;
        this.idempotency = idempotency;
    }

    @PostMapping
    public ResponseEntity<?> create(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateLinkRequest body,
            HttpServletRequest request) {

        String userId = AuthInterceptor.userId(request);

        if (idempotencyKey == null) {
            return created(links.create(userId, body.targetUrl(), body.customCode()));
        }

        Outcome outcome = idempotency.begin(userId, idempotencyKey);

        if (outcome instanceof Replay replay) {
            return ResponseEntity.status(replay.statusCode())
                    .header("Idempotent-Replay", "true")
                    .body(replay.body());
        }

        String storeKey = ((Proceed) outcome).storeKey();
        try {
            LinkResponse response = LinkResponse.from(links.create(userId, body.targetUrl(), body.customCode()));
            idempotency.complete(storeKey, HttpStatus.CREATED.value(), response);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (RuntimeException e) {
            idempotency.release(storeKey); // failed requests must stay retryable
            throw e;
        }
    }

    @GetMapping
    public LinksPage list(
            @RequestParam(name = "limit", defaultValue = "20") int limit,
            @RequestParam(name = "cursor", required = false) String cursor,
            HttpServletRequest request) {

        LinkService.LinkPage page = links.list(AuthInterceptor.userId(request), limit, cursor);
        return new LinksPage(page.items().stream().map(LinkResponse::from).toList(), page.nextCursor());
    }

    @PatchMapping("/{shortCode}")
    public LinkResponse update(@PathVariable String shortCode,
                               @Valid @RequestBody UpdateLinkRequest body,
                               HttpServletRequest request) {
        ShortCodes.requireValidParam(shortCode);
        return LinkResponse.from(links.update(AuthInterceptor.userId(request), shortCode, body.targetUrl()));
    }

    @PatchMapping("/{shortCode}/status")
    public LinkResponse setActive(@PathVariable String shortCode,
                                  @Valid @RequestBody SetActiveRequest body,
                                  HttpServletRequest request) {
        ShortCodes.requireValidParam(shortCode);
        return LinkResponse.from(links.setActive(AuthInterceptor.userId(request), shortCode, body.isActive()));
    }

    @DeleteMapping("/{shortCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String shortCode, HttpServletRequest request) {
        ShortCodes.requireValidParam(shortCode);
        links.delete(AuthInterceptor.userId(request), shortCode);
    }

    private static ResponseEntity<LinkResponse> created(Link link) {
        return ResponseEntity.status(HttpStatus.CREATED).body(LinkResponse.from(link));
    }
}
