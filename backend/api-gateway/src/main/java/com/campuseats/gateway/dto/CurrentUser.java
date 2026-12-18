package com.campuseats.gateway.dto;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The caller, taken from the validated JWT. This is the only source of the identity
 * that the gateway sends to internal services.
 */
public record CurrentUser(Long id, String username) {

    public static CurrentUser from(Jwt jwt) {
        return new CurrentUser(Long.valueOf(jwt.getSubject()), jwt.getClaimAsString("username"));
    }
}
