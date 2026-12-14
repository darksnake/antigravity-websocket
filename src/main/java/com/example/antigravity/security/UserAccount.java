package com.example.antigravity.security;

public record UserAccount(
        String username,
        String password,
        String role
) {
}
