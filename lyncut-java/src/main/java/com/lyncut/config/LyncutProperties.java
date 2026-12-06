package com.lyncut.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Typed, validated config. A bad value stops startup (fail fast, like the Zod env schema). */
@Validated
@ConfigurationProperties(prefix = "lyncut")
public record LyncutProperties(
        @Size(min = 32, message = "JWT_SECRET must be at least 32 characters") String jwtSecret,
        @DefaultValue("true") boolean blockPrivateAddresses,
        @DefaultValue("5000") @Min(0) long shutdownDrainMs,
        @DefaultValue("") String workerName,
        @Valid @DefaultValue RateLimit rateLimit,
        @DefaultValue("") String corsOrigins) {

    public record RateLimit(
            @DefaultValue("5") @Positive int authMax,
            @DefaultValue("3") @Positive int refreshMax,
            @DefaultValue("60") @Positive int apiMax) {}
}
