package com.billavenue.bbps.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * Auth success payload — field order legacy-identical: token, userId, name, email.
 */
@Data
@AllArgsConstructor
public class LoginResponse {
    private String token;
    private Long userId;
    private String name;
    private String email;
}
