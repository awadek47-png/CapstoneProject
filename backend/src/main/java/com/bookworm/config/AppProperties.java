package com.bookworm.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Typed view of the {@code app.*} settings in application.yml (all overridable by env vars). */
@ConfigurationProperties(prefix = "app")
public record AppProperties(String timezone, Jwt jwt, Admin admin, Returns returns) {

    public record Jwt(String secret, long ttlSeconds) {
    }

    public record Admin(String email, String password) {
    }

    public record Returns(boolean autoApprove) {
    }
}
