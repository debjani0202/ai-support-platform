package com.supportai.security.jwt;

import java.time.Instant;
import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtConfigTest {

    private static final String ISSUER = "ai-support-platform";

    private JwtEncoder encoder;
    private JwtConfig jwtConfig;
    private org.springframework.security.oauth2.jwt.JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        jwtConfig = new JwtConfig();

        // Use a dedicated test secret, never the application's production secret.
        byte[] secretBytes = "01234567890123456789012345678901"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);

        SecretKey secretKey = new SecretKeySpec(
                secretBytes,
                "HmacSHA256"
        );

        encoder = jwtConfig.jwtEncoder(secretKey);
        decoder = jwtConfig.jwtDecoder(secretKey);
    }

    @Test
    void acceptsValidToken() {
        Instant now = Instant.now();

        String token = createToken(
                ISSUER, "CUSTOMER", "1", now, now.plusSeconds(300)
        );

        assertDoesNotThrow(() -> decoder.decode(token));
    }

    @Test
    void rejectsExpiredToken() {
        Instant now = Instant.now();

        String token = createToken(
                ISSUER, "CUSTOMER", "1",
                now.minusSeconds(120), now.minusSeconds(60)
        );

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsTokenWithWrongIssuer() {
        Instant now = Instant.now();

        String token = createToken(
                "unexpected-issuer", "CUSTOMER", "1",
                now, now.plusSeconds(300)
        );

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsTokenWithoutRole() {
        Instant now = Instant.now();

        String token = createToken(
                ISSUER, null, "1", now, now.plusSeconds(300)
        );

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsTokenWithUnsupportedRole() {
        Instant now = Instant.now();

        String token = createToken(
                ISSUER, "SUPERUSER", "1", now, now.plusSeconds(300)
        );

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsTokenWithMissingSubject() {
        Instant now = Instant.now();

        String token = createToken(
                ISSUER, "CUSTOMER", null, now, now.plusSeconds(300)
        );

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsTokenWithNonNumericSubject() {
        Instant now = Instant.now();

        String token = createToken(
                ISSUER, "CUSTOMER", "abc", now, now.plusSeconds(300)
        );

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsTokenWithZeroSubject() {
        Instant now = Instant.now();

        String token = createToken(
                ISSUER, "CUSTOMER", "0", now, now.plusSeconds(300)
        );

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    private String createToken(
            String issuer,
            String role,
            String subject,
            Instant issuedAt,
            Instant expiration
    ) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(expiration)
                .claim("email", "jwt-test@example.com");

        if (subject != null) {
            claims.subject(subject);
        }

        if (role != null) {
            claims.claim("role", role);
        }

        JwsHeader header = JwsHeader
                .with(MacAlgorithm.HS256)
                .build();

        return encoder.encode(
                JwtEncoderParameters.from(header, claims.build())
        ).getTokenValue();
    }

    @Test
    void jwtSecretKey_rejectsKeyShorterThan32Bytes() {
        byte[] shortBytes = new byte[31];
        String shortBase64 = Base64.getEncoder().encodeToString(shortBytes);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> jwtConfig.jwtSecretKey(shortBase64)
        );

        assertTrue(ex.getMessage().contains("must be at least 256 bits (32 bytes)"));
        assertTrue(ex.getMessage().contains("31 bytes"));
    }

    @Test
    void jwtSecretKey_acceptsKeyOf32Bytes() {
        byte[] validBytes = new byte[32];
        for (int i = 0; i < 32; i++) {
            validBytes[i] = (byte) (i + 1);
        }
        String validBase64 = Base64.getEncoder().encodeToString(validBytes);

        SecretKey key = jwtConfig.jwtSecretKey(validBase64);

        assertNotNull(key);
        assertEquals("HmacSHA256", key.getAlgorithm());
        assertEquals(32, key.getEncoded().length);
    }

    @Test
    void jwtSecretKey_acceptsKeyGreaterThan32Bytes() {
        byte[] longBytes = new byte[64];
        String longBase64 = Base64.getEncoder().encodeToString(longBytes);

        SecretKey key = jwtConfig.jwtSecretKey(longBase64);

        assertNotNull(key);
        assertEquals(64, key.getEncoded().length);
    }

    @Test
    void jwtSecretKey_rejectsNullOrBlankOrInvalidBase64() {
        assertThrows(
                IllegalArgumentException.class,
                () -> jwtConfig.jwtSecretKey(null)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> jwtConfig.jwtSecretKey("   ")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> jwtConfig.jwtSecretKey("!!!not-valid-base64???")
        );
    }
}