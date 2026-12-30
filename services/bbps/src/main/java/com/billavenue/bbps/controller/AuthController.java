package com.billavenue.bbps.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.LoginRequest;
import com.billavenue.bbps.dto.LoginResponse;
import com.billavenue.bbps.dto.RegisterRequest;
import com.billavenue.bbps.service.AuthService;

import jakarta.validation.Valid;

/**
 * Auth endpoints {@code POST /api/v1/auth/register|login} — route, envelope and
 * message texts byte-compatible with the legacy AuthController.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AuthService authService;

    /**
     * @param authService auth business logic
     */
    public AuthController(final AuthService authService) {
        this.authService = authService;
    }

    /**
     * Registers a user.
     *
     * @param request registration payload
     * @return 200 {@code ApiResponse<LoginResponse>} with message
     *         {@code "User registered successfully"}
     */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<LoginResponse>> register(@Valid @RequestBody final RegisterRequest request) {
        log.info("Registration request for email: {}", request.getEmail());
        LoginResponse response = authService.register(request);
        return ResponseEntity.ok(ApiResponse.success("User registered successfully", response));
    }

    /**
     * Logs a user in.
     *
     * @param request login payload
     * @return 200 {@code ApiResponse<LoginResponse>} with message
     *         {@code "Login successful"}
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody final LoginRequest request) {
        log.info("Login request for email: {}", request.getEmail());
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success("Login successful", response));
    }
}
