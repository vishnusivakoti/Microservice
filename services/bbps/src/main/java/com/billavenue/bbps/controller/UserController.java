package com.billavenue.bbps.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.UpdateUserRequest;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.service.UserService;

import jakarta.validation.Valid;

/**
 * User endpoints {@code GET|PUT /api/v1/users/{userId}} — byte-compatible with
 * the legacy UserController, <b>including the entity leak</b>: the response
 * {@code data} carries the full {@link User} (password, encrypted fields,
 * array-form timestamps) because the frontend may depend on those fields
 * (DESIGN-LOCK §3.2).
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private final UserService userService;

    /**
     * @param userService user business logic
     */
    public UserController(final UserService userService) {
        this.userService = userService;
    }

    /**
     * Fetches a user by id (PAN/Aadhaar decrypted in the response).
     *
     * @param userId user id
     * @return 200 {@code ApiResponse<User>} with message
     *         {@code "User fetched successfully"}
     */
    @GetMapping("/{userId}")
    public ResponseEntity<ApiResponse<User>> getUserById(@PathVariable final Long userId) {
        log.info("Fetching user with ID: {}", userId);
        User user = userService.getUserById(userId);
        return ResponseEntity.ok(ApiResponse.success("User fetched successfully", user));
    }

    /**
     * Updates a user's PAN/Aadhaar.
     *
     * @param userId  user id
     * @param request new PAN/Aadhaar values
     * @return 200 {@code ApiResponse<User>} with message
     *         {@code "User updated successfully"}
     */
    @PutMapping("/{userId}")
    public ResponseEntity<ApiResponse<User>> updateUser(
            @PathVariable final Long userId,
            @Valid @RequestBody final UpdateUserRequest request) {
        log.info("Updating user with ID: {}", userId);
        User user = userService.updateUser(userId, request);
        return ResponseEntity.ok(ApiResponse.success("User updated successfully", user));
    }
}
