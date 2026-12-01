package com.railway.security.test;

import java.time.Duration;
import java.util.List;

import com.railway.security.JwtSupport;
import com.railway.security.TokenIssuer;

import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

/**
 * Test-only stand-in for Keycloak (shipped in security-common's test-jar). Integration tests replace the
 * JWKS-based decoder with {@link #decoder()} / {@link #reactiveDecoder()} via
 * {@code @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#decoder")}.
 */
public final class TestJwt {

    /** what a Keycloak realm URL looks like; tokens from any other issuer must be rejected */
    public static final String ISSUER = "https://keycloak.test/auth/realms/railway";

    private static final TokenIssuer KEYCLOAK = TokenIssuer.withGeneratedKey(Duration.ofMinutes(10), ISSUER);
    /** a second, unrelated key: tokens it signs must be rejected */
    private static final TokenIssuer FOREIGN = TokenIssuer.withGeneratedKey(Duration.ofMinutes(10), ISSUER);

    private TestJwt() {
    }

    public static JwtDecoder decoder() {
        return JwtSupport.decoderFromPublicKey(KEYCLOAK.publicKey(), ISSUER);
    }

    public static ReactiveJwtDecoder reactiveDecoder() {
        return JwtSupport.reactiveDecoderFromPublicKey(KEYCLOAK.publicKey(), ISSUER);
    }

    public static String bearer(String user, String... roles) {
        return "Bearer " + KEYCLOAK.issue(user, List.of(roles));
    }

    public static String bearerSignedByForeignKey(String user, String... roles) {
        return "Bearer " + FOREIGN.issue(user, List.of(roles));
    }

    /** A genuine token from the right issuer, but issued for another application. */
    public static String bearerForAnotherAudience(String user, String... roles) {
        return "Bearer " + KEYCLOAK.issue(user, List.of(roles), List.of("some-other-app"));
    }
}
