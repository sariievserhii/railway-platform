package com.railway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;

import com.railway.security.test.ForgedTokens;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class JwtSupportTest {

    private static final String ISSUER = "https://keycloak.test/auth/realms/railway";

    private final TokenIssuer keycloak = TokenIssuer.withGeneratedKey(Duration.ofMinutes(5), ISSUER);
    private final JwtDecoder decoder = JwtSupport.decoderFromPublicKey(keycloak.publicKey(), ISSUER);

    private static String raw(String bearer) {
        return bearer.substring("Bearer ".length());
    }

    @Test
    void acceptsTokenFromTheRealmForThisApi() {
        var jwt = decoder.decode(keycloak.issue("alice", List.of(Roles.VIEWER)));
        assertThat(jwt.getClaimAsString(JwtSupport.USERNAME_CLAIM)).isEqualTo("alice");
        assertThat(jwt.getClaimAsStringList(JwtSupport.ROLES_CLAIM)).containsExactly(Roles.VIEWER);
        assertThat(jwt.getAudience()).contains(JwtSupport.AUDIENCE);
    }

    @Test
    void rejectsATokenIssuedForAnotherApplication() {
        String otherAudience = keycloak.issue("alice", List.of(Roles.ADMIN), List.of("some-other-app"));
        assertThatThrownBy(() -> decoder.decode(otherAudience)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsATokenFromAnotherIssuer() {
        TokenIssuer otherRealm = TokenIssuer.withGeneratedKey(Duration.ofMinutes(5), "https://evil.example/realms/railway");
        JwtDecoder sameKeyDifferentIssuer = JwtSupport.decoderFromPublicKey(otherRealm.publicKey(), ISSUER);
        assertThatThrownBy(() -> sameKeyDifferentIssuer.decode(otherRealm.issue("mallory", List.of(Roles.ADMIN))))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsHs256TokenSignedWithOldSharedSecret() {
        assertThatThrownBy(() -> decoder.decode(raw(ForgedTokens.hs256WithOldSecret()))).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsUnsignedToken() {
        assertThatThrownBy(() -> decoder.decode(raw(ForgedTokens.algNone()))).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTokenSignedByAnotherRsaKey() {
        String foreign = TokenIssuer.withGeneratedKey(Duration.ofMinutes(5), ISSUER).issue("mallory", List.of(Roles.ADMIN));
        assertThatThrownBy(() -> decoder.decode(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenIsRejectedOnceItsTtlHasPassed() {
        String token = keycloak.issue("bob", List.of());
        var validator = new JwtTimestampValidator();
        validator.setClock(java.time.Clock.offset(java.time.Clock.systemUTC(), Duration.ofHours(2)));
        var twoHoursLater = NimbusJwtDecoder.withPublicKey(keycloak.publicKey()).build();
        twoHoursLater.setJwtValidator(validator);

        assertThatThrownBy(() -> twoHoursLater.decode(token)).isInstanceOf(JwtException.class);
    }
}
