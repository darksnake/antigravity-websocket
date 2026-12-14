package com.example.antigravity.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Standard RFC 7519 HS256 JWT generator and validator backed by Spring Boot 4's Jackson 3 JsonMapper.
 */
@Service
public class JwtService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();

    private final JsonMapper jsonMapper;
    private final byte[] secretBytes;
    private final long expirationMs;

    public JwtService(
            JsonMapper jsonMapper,
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms:3600000}") long expirationMs
    ) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("app.jwt.secret must be at least 32 bytes long");
        }
        this.jsonMapper = jsonMapper;
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.expirationMs = expirationMs;
    }

    public IssuedToken generateToken(String username, String role) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusMillis(expirationMs);

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", username);
        payload.put("role", role.toLowerCase(Locale.ROOT));
        payload.put("iat", now.getEpochSecond());
        payload.put("exp", expiresAt.getEpochSecond());

        String encodedHeader = encodeJson(header);
        String encodedPayload = encodeJson(payload);
        String signingInput = encodedHeader + "." + encodedPayload;
        String encodedSignature = BASE64_URL_ENCODER.encodeToString(sign(signingInput));

        return new IssuedToken(signingInput + "." + encodedSignature, expiresAt);
    }

    public JwtClaims parseAndValidate(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("JWT token is missing");
        }

        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new IllegalArgumentException("Malformed JWT token");
        }

        Map<String, Object> header = decodeJson(parts[0]);
        if (!"HS256".equals(header.get("alg"))) {
            throw new IllegalArgumentException("Unsupported JWT algorithm");
        }

        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSig = sign(signingInput);
        byte[] providedSig;
        try {
            providedSig = BASE64_URL_DECODER.decode(parts[2]);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid JWT signature encoding", ex);
        }

        if (!MessageDigest.isEqual(expectedSig, providedSig)) {
            throw new IllegalArgumentException("Invalid JWT signature");
        }

        Map<String, Object> payload = decodeJson(parts[1]);
        String username = payload.get("sub") != null ? payload.get("sub").toString() : null;
        String role = payload.get("role") != null ? payload.get("role").toString() : null;
        Number exp = payload.get("exp") instanceof Number number ? number : null;

        if (username == null || username.isBlank() || role == null || role.isBlank() || exp == null) {
            throw new IllegalArgumentException("JWT token is missing required claims");
        }

        Instant expiresAt = Instant.ofEpochSecond(exp.longValue());
        if (Instant.now().isAfter(expiresAt)) {
            throw new IllegalArgumentException("JWT token has expired");
        }

        return new JwtClaims(username, role.toLowerCase(Locale.ROOT), expiresAt);
    }

    public Authentication toAuthentication(JwtClaims claims) {
        String authority = "ROLE_" + claims.role().toUpperCase(Locale.ROOT);
        return new UsernamePasswordAuthenticationToken(
                claims.username(),
                null,
                List.of(new SimpleGrantedAuthority(authority))
        );
    }

    private String encodeJson(Map<String, Object> map) {
        byte[] jsonBytes = jsonMapper.writeValueAsBytes(map);
        return BASE64_URL_ENCODER.encodeToString(jsonBytes);
    }

    private Map<String, Object> decodeJson(String base64Url) {
        try {
            byte[] decoded = BASE64_URL_DECODER.decode(base64Url);
            return jsonMapper.readValue(decoded, new TypeReference<>() {});
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Failed to decode JWT JSON segment", ex);
        }
    }

    private byte[] sign(String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALGORITHM));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to sign JWT token", ex);
        }
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }

    public record JwtClaims(String username, String role, Instant expiresAt) {
    }
}
