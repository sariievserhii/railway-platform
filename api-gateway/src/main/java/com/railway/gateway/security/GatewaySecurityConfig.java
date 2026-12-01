package com.railway.gateway.security;

import com.railway.security.JwtSupport;
import com.railway.security.Roles;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint;
import reactor.core.publisher.Mono;

/**
 * Who may call what at the edge. Identity (login, passwords, MFA, brute-force protection, token signing) is
 * Keycloak's job; the gateway is a pure resource server that verifies Keycloak's tokens (signature via the
 * realm's JWKS, issuer, audience, expiry). Services re-verify the token and enforce roles themselves.
 */
@Configuration(proxyBeanMethods = false)
public class GatewaySecurityConfig {

    /** Named like the servlet services' decoder, so tests replace both the same way (@TestBean "jwtDecoder"). */
    @Bean
    ReactiveJwtDecoder jwtDecoder(@Value("${railway.security.jwk-set-uri}") String jwkSetUri,
                                  @Value("${railway.security.issuer}") String issuer) {
        return JwtSupport.reactiveDecoder(jwkSetUri, issuer);
    }

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        Converter<Jwt, ? extends AbstractAuthenticationToken> converter = JwtSupport.authenticationConverter();
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)   // stateless bearer tokens, no cookies
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .authorizeExchange(ex -> ex
                        .pathMatchers("/actuator/health").permitAll()
                        // Swagger UI and the services' OpenAPI descriptions (no data; calls still need a token)
                        .pathMatchers("/swagger-ui.html", "/swagger-ui/**", "/webjars/swagger-ui/**",
                                "/v3/api-docs", "/v3/api-docs/**").permitAll()
                        // only reachable via the circuit breaker's internal forward, never directly
                        .pathMatchers("/fallback/**").denyAll()
                        .pathMatchers("/actuator/**").hasRole(Roles.ADMIN)
                        .anyExchange().authenticated())
                .oauth2ResourceServer(o -> o
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(token -> Mono.justOrEmpty(converter.convert(token))))
                        .authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterAfter(new GatewayAuditFilter.PrincipalCapture(), SecurityWebFiltersOrder.AUTHENTICATION)
                .build();
    }
}
