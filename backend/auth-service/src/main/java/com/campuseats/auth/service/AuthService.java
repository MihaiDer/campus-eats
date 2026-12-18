package com.campuseats.auth.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campuseats.auth.dto.LoginRequest;
import com.campuseats.auth.dto.RegisterRequest;
import com.campuseats.auth.dto.TokenResponse;
import com.campuseats.auth.dto.UserResponse;
import com.campuseats.auth.entity.UserAccount;
import com.campuseats.auth.exception.InvalidCredentialsException;
import com.campuseats.auth.exception.UsernameTakenException;
import com.campuseats.auth.repository.UserAccountRepository;

@Service
public class AuthService {

    private final UserAccountRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    public AuthService(UserAccountRepository userRepository, PasswordEncoder passwordEncoder,
                       TokenService tokenService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new UsernameTakenException(request.username());
        }
        String hash = passwordEncoder.encode(request.password());
        UserAccount saved = userRepository.save(new UserAccount(request.username(), hash));
        return new UserResponse(saved.getId(), saved.getUsername());
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        // Same error for "unknown user" and "wrong password", so attackers cannot guess usernames
        UserAccount user = userRepository.findByUsername(request.username())
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(InvalidCredentialsException::new);
        return new TokenResponse(tokenService.createToken(user), user.getUsername());
    }
}
