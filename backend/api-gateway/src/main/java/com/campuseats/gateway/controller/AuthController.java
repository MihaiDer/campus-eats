package com.campuseats.gateway.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.campuseats.gateway.client.AuthClient;
import com.campuseats.gateway.dto.LoginRequest;
import com.campuseats.gateway.dto.RegisterRequest;
import com.campuseats.gateway.dto.TokenResponse;
import com.campuseats.gateway.dto.UserResponse;

/**
 * Public, no token needed (see SecurityConfig). Validation happens in auth-service.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthClient authClient;

    public AuthController(AuthClient authClient) {
        this.authClient = authClient;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@RequestBody RegisterRequest request) {
        return authClient.register(request);
    }

    @PostMapping("/login")
    public TokenResponse login(@RequestBody LoginRequest request) {
        return authClient.login(request);
    }
}
