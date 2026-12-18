package com.campuseats.gateway.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.campuseats.gateway.dto.LoginRequest;
import com.campuseats.gateway.dto.RegisterRequest;
import com.campuseats.gateway.dto.TokenResponse;
import com.campuseats.gateway.dto.UserResponse;

/**
 * HTTP client for auth-service. Error responses (4xx/5xx) become RestClientResponseException,
 * which DownstreamExceptionHandler passes back to the caller unchanged.
 */
@Component
public class AuthClient {

    private final RestClient restClient;

    public AuthClient(@Qualifier("authRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public UserResponse register(RegisterRequest request) {
        return restClient.post().uri("/auth/register")
                .body(request)
                .retrieve()
                .body(UserResponse.class);
    }

    public TokenResponse login(LoginRequest request) {
        return restClient.post().uri("/auth/login")
                .body(request)
                .retrieve()
                .body(TokenResponse.class);
    }
}
