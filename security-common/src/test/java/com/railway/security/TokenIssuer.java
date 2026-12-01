package com.railway.security;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * TEST ONLY: signs JWTs shaped like Keycloak's (RS256, issuer, audience, roles, preferred_username), so tests can
 * call secured endpoints without a running Keycloak. Production code never issues tokens: Keycloak does.
 */
public class TokenIssuer {

    private final RSAKey rsaKey;
    private final JwtEncoder encoder;
    private final Duration ttl;
    private final String issuer;

    public TokenIssuer(RSAKey rsaKey, Duration ttl, String issuer) {
        this.issuer = issuer;
        this.rsaKey = rsaKey;
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
        this.ttl = ttl;
    }

    /** Fresh 2048-bit key pair; tokens become invalid when the process restarts. */
    public static TokenIssuer withGeneratedKey(Duration ttl, String issuer) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            return new TokenIssuer(toJwk((RSAPublicKey) pair.getPublic(), (RSAPrivateCrtKey) pair.getPrivate()), ttl, issuer);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot generate RSA key pair", e);
        }
    }


    private static RSAKey toJwk(RSAPublicKey publicKey, RSAPrivateCrtKey privateKey) throws JOSEException {
        RSAKey key = new RSAKey.Builder(publicKey).privateKey(privateKey).build();
        // stable key id derived from the public key, so all replicas sharing a key publish the same kid
        return new RSAKey.Builder(key).keyID(key.computeThumbprint().toString()).build();
    }

    public String issue(String username, Collection<String> roles) {
        return issue(username, roles, List.of(JwtSupport.AUDIENCE));
    }

    /** Lets tests mint a token for another audience (must be rejected). */
    public String issue(String username, Collection<String> roles, List<String> audience) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(username)
                .audience(audience)
                .claim(JwtSupport.USERNAME_CLAIM, username)
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim(JwtSupport.ROLES_CLAIM, List.copyOf(roles))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(rsaKey.getKeyID()).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public Duration ttl() {
        return ttl;
    }
    public RSAPublicKey publicKey() {
        try {
            return rsaKey.toRSAPublicKey();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Public part only: never contains the private exponent. */
    public Map<String, Object> publicJwkSet() {
        return new JWKSet(rsaKey.toPublicJWK()).toJSONObject();
    }
}
