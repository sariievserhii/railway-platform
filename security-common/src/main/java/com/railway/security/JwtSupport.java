package com.railway.security;

import java.security.interfaces.RSAPublicKey;
import java.util.Collection;
import java.util.List;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * Token validation shared by gateway and services. Tokens are issued by Keycloak (realm {@code railway}).
 * A token is accepted only if all of these hold:
 * <ul>
 *   <li>signed with RS256 by one of the issuer's current keys (JWKS); HMAC and {@code alg: none} are rejected</li>
 *   <li>issued by the configured issuer (the realm URL)</li>
 *   <li>meant for this API: audience contains {@value #AUDIENCE} (a token Keycloak issued for another
 *       application can't be replayed here)</li>
 *   <li>not expired / not used before its start time</li>
 * </ul>
 */
public final class JwtSupport {

    /** The audience every token for this API must carry (Keycloak audience mapper). */
    public static final String AUDIENCE = "railway-api";
    /** Top-level claim with the realm roles (Keycloak realm-role mapper). */
    public static final String ROLES_CLAIM = "roles";
    /** Readable user / client name used as the principal (audit logs, rate-limit keys). */
    public static final String USERNAME_CLAIM = "preferred_username";

    private JwtSupport() {
    }

    /** Services: verify with the issuer's public keys, fetched from its JWKS endpoint (cached, refreshed on rotation). */
    public static JwtDecoder decoder(String jwkSetUri, String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).jwsAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(validator(issuer));
        return decoder;
    }

    /** Gateway (reactive) equivalent of {@link #decoder(String, String)}. */
    public static ReactiveJwtDecoder reactiveDecoder(String jwkSetUri, String issuer) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwkSetUri)
                .jwsAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(validator(issuer));
        return decoder;
    }

    /** Tests: verify against a known public key. */
    public static JwtDecoder decoderFromPublicKey(RSAPublicKey key, String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(key).signatureAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(validator(issuer));
        return decoder;
    }

    /** Tests (reactive): verify against a known public key. */
    public static ReactiveJwtDecoder reactiveDecoderFromPublicKey(RSAPublicKey key, String issuer) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withPublicKey(key)
                .signatureAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(validator(issuer));
        return decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(String issuer) {
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<Collection<String>>(JwtClaimNames.AUD,
                aud -> aud != null && aud.contains(AUDIENCE));
        return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer), audience);
    }

    /** Maps the {@code roles} claim to {@code ROLE_*} authorities; the principal name is the readable username. */
    public static Converter<Jwt, AbstractAuthenticationToken> authenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(ROLES_CLAIM);
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> granted = authorities.convert(jwt);
            return granted == null ? List.of() : granted;
        });
        converter.setPrincipalClaimName(USERNAME_CLAIM);
        return converter;
    }
}
