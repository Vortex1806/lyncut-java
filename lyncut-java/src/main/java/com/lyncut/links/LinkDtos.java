package com.lyncut.links;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class LinkDtos {

    private LinkDtos() {}

    public record CreateLinkRequest(
            @NotBlank @Size(max = 2048) String targetUrl,
            @Size(min = 4, max = 32) String customCode) {}

    public record UpdateLinkRequest(@NotBlank @Size(max = 2048) String targetUrl) {}

    public record SetActiveRequest(@JsonProperty("isActive") @NotNull Boolean isActive) {}

    /** Allowlist response: userId is deliberately absent. */
    public record LinkResponse(
            String id,
            String shortCode,
            String targetUrl,
            @JsonProperty("isActive") boolean isActive,
            int visitCount,
            Instant createdAt,
            Instant updatedAt) {

        public static LinkResponse from(Link link) {
            return new LinkResponse(link.getId(), link.getShortCode(), link.getTargetUrl(), link.isActive(),
                    link.getVisitCount(), link.getCreatedAt(), link.getUpdatedAt());
        }
    }

    public record LinksPage(List<LinkResponse> items, String nextCursor) {}
}
