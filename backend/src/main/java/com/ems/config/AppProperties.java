package com.ems.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String timezone,
        String frontendUrl,
        Storage storage,
        Jwt jwt,
        Cookie cookie,
        Cors cors,
        Bootstrap bootstrap,
        Jobs jobs) {

    public record Storage(String path) {
    }

    public record Jwt(String secret, Duration accessTtl, Duration refreshTtl) {
    }

    public record Cookie(String name, boolean secure, String sameSite) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Bootstrap(String adminEmail, String adminPassword, boolean demoData) {
    }

    public record Jobs(boolean enabled, String dayCloseCron, String yearRolloverCron) {
    }
}
