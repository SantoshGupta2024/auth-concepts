package com.example.jwtdemo.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Cookie cookie, Csrf csrf) {

    public record Jwt(String secret, String issuer, Duration accessTtl, Duration refreshTtl) {
    }

    public record Cors(String allowedOrigin, boolean rejectDisallowedOrigins) {
    }

    public record Cookie(String name, String sameSite) {
    }

    public record Csrf(boolean cookieModeProtection) {
    }
}
