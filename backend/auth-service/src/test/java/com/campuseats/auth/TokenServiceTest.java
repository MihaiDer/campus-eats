package com.campuseats.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.campuseats.auth.config.JwtProperties;
import com.campuseats.auth.config.SecurityBeans;
import com.campuseats.auth.entity.UserAccount;
import com.campuseats.auth.service.TokenService;

/**
 * Plain unit test (no Spring context, no database): checks the tokens auth-service issues.
 */
class TokenServiceTest {

    private static final String SECRET = "test-secret-that-is-at-least-32-bytes-long!";

    private final JwtProperties properties = new JwtProperties(SECRET, "campuseats-auth", Duration.ofHours(1));
    private final TokenService tokenService =
            new TokenService(new SecurityBeans().jwtEncoder(properties), properties);

    @Test
    void tokenContainsUserIdUsernameIssuerAndExpiry() {
        String token = tokenService.createToken(user(7L, "alice"));

        Jwt jwt = decoderFor(SECRET).decode(token);

        assertThat(jwt.getSubject()).isEqualTo("7");
        assertThat(jwt.getClaimAsString("username")).isEqualTo("alice");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("campuseats-auth");
        assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt());
    }

    @Test
    void tokenIsRejectedWithADifferentSecret() {
        String token = tokenService.createToken(user(7L, "alice"));

        assertThatThrownBy(() -> decoderFor("another-secret-that-is-also-32-bytes-long").decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretIsRefusedAtStartup() {
        assertThatThrownBy(() -> new JwtProperties("too-short", "campuseats-auth", Duration.ofHours(1)))
                .isInstanceOf(IllegalStateException.class);
    }

    private static NimbusJwtDecoder decoderFor(String secret) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    private static UserAccount user(Long id, String username) {
        UserAccount user = new UserAccount(username, "hash");
        ReflectionTestUtils.setField(user, "id", id); // the database normally assigns the id
        return user;
    }
}
