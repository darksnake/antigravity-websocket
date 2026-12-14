package com.example.antigravity.controller;

import com.example.antigravity.model.LoginRequest;
import com.example.antigravity.model.LoginResponse;
import com.example.antigravity.security.JwtService;
import com.example.antigravity.security.PropertiesUserStore;
import com.example.antigravity.security.UserAccount;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final PropertiesUserStore userStore;
    private final JwtService jwtService;

    public AuthController(
            AuthenticationManager authenticationManager,
            PropertiesUserStore userStore,
            JwtService jwtService
    ) {
        this.authenticationManager = authenticationManager;
        this.userStore = userStore;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        if (request == null || request.username() == null || request.password() == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Username and password are required"));
        }

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.username().trim(), request.password())
            );
        } catch (BadCredentialsException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid username or password"));
        }

        UserAccount account = userStore.findAccount(request.username().trim())
                .orElseThrow(() -> new BadCredentialsException("User not found"));

        JwtService.IssuedToken issued = jwtService.generateToken(account.username(), account.role());

        return ResponseEntity.ok(new LoginResponse(
                issued.token(),
                "Bearer",
                account.username(),
                account.role(),
                issued.expiresAt().toString()
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, String>> me(Authentication authentication) {
        String role = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()).toLowerCase(Locale.ROOT))
                .findFirst()
                .orElse("user");

        return ResponseEntity.ok(Map.of(
                "username", authentication.getName(),
                "role", role
        ));
    }
}
