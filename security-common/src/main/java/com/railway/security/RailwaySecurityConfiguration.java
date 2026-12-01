package com.railway.security;

import com.railway.security.audit.SecurityAuditFilter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Stateless JWT resource-server setup shared by all servlet services.
 * Import it with {@code @Import(RailwaySecurityConfiguration.class)} and declare an {@link AuthorizationRules} bean.
 * Tokens come from Keycloak; services only verify them (public keys from the realm's JWKS endpoint).
 */
@Configuration(proxyBeanMethods = false)
public class RailwaySecurityConfiguration {

    /** Spring Security's filter chain runs at order -100; the audit filter must wrap it to see its rejections. */
    private static final int AUDIT_FILTER_ORDER = -101;

    @Bean
    JwtDecoder jwtDecoder(@Value("${railway.security.jwk-set-uri}") String jwkSetUri,
                          @Value("${railway.security.issuer}") String issuer) {
        return JwtSupport.decoder(jwkSetUri, issuer);
    }

    @Bean
    BearerTokenPropagationInterceptor bearerTokenPropagationInterceptor() {
        return new BearerTokenPropagationInterceptor();
    }

    @Bean
    FilterRegistrationBean<SecurityAuditFilter> securityAuditFilter() {
        FilterRegistrationBean<SecurityAuditFilter> registration = new FilterRegistrationBean<>(new SecurityAuditFilter());
        registration.setOrder(AUDIT_FILTER_ORDER);
        return registration;
    }

    // every service declares exactly one AuthorizationRules bean; the IDE sees all services' beans at once.
    // java:S4502 (CSRF disabled) reviewed: these APIs are stateless and authenticate only with a bearer token in
    // the Authorization header. CSRF abuses credentials a browser attaches on its own (cookies, basic auth); a
    // bearer header is never attached automatically, so a forged cross-site request arrives unauthenticated (401).
    @SuppressWarnings({"SpringJavaInjectionPointsAutowiringInspection", "java:S4502"})
    @Bean
    SecurityFilterChain railwaySecurityFilterChain(HttpSecurity http, AuthorizationRules rules) {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    // the OpenAPI description (endpoints and shapes, no data) is public: Swagger UI loads it before login
                    auth.requestMatchers("/v3/api-docs", "/v3/api-docs/**").permitAll();
                    auth.requestMatchers("/actuator/health", "/actuator/health/liveness",
                            "/actuator/health/readiness", "/error").permitAll();
                    rules.configure(auth);
                    auth.requestMatchers("/actuator/**").hasRole(Roles.ADMIN);
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(o -> o
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(JwtSupport.authenticationConverter()))
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterAfter(new SecurityAuditFilter.PrincipalCapture(), BearerTokenAuthenticationFilter.class)
                .build();
    }
}
