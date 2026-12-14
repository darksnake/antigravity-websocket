package com.example.antigravity.model;

public record LoginResponse(
        String token,
        String tokenType,
        String username,
        String role,
        String expiresAt
) {
}
