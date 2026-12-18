package com.campuseats.gateway.config;

import java.nio.charset.StandardCharsets;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under "app" in application.yml.
 */
@ConfigurationProperties("app")
public record GatewayProperties(Jwt jwt, Services services, Cors cors) {

    public record Jwt(String secret, String issuer) {

        public Jwt {
            // HS256 needs a key of at least 256 bits (32 bytes); fail fast at startup otherwise
            if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
                throw new IllegalStateException("JWT_SECRET must be at least 32 bytes long");
            }
        }
    }

    public record Services(String authUrl, String orderUrl, String analyticsUrl) {
    }

    public record Cors(String allowedOrigin) {
    }
}
