package com.railway.discovery;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Without this, anyone who can reach port 8761 could register a fake "dispatch-service" instance and the
 * gateway would route real traffic, including users' JWTs, to it. Now every registry call needs credentials
 * (clients put them in the URL: {@code http://eureka:<password>@discovery-server:8761/eureka}).
 */
@Configuration(proxyBeanMethods = false)
public class RegistrySecurityConfig {

    /*
     * java:S4502 (CSRF disabled for /eureka/**) reviewed: Eureka clients are services, not browsers, and send no CSRF
     * token. The registry uses basic auth (which browsers do cache), so the remaining exposure is an administrator's
     * browser: the port is bound to 127.0.0.1 only, and registrations must be JSON or XML, which a cross-site form
     * cannot send (any other content type is a CORS preflight, which the registry does not allow). The dashboard
     * itself keeps CSRF protection.
     */
    @SuppressWarnings("java:S4502")
    @Bean
    SecurityFilterChain registrySecurity(HttpSecurity http) {
        return http
                // Eureka clients don't send CSRF tokens; the API is stateless basic auth
                .csrf(csrf -> csrf.ignoringRequestMatchers("/eureka/**"))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}
