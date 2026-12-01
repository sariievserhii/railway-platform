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
 * (clients put them in the URL: http://eureka:&lt;password&gt;@discovery-server:8761/eureka).
 */
@Configuration(proxyBeanMethods = false)
public class RegistrySecurityConfig {

    @Bean
    SecurityFilterChain registrySecurity(HttpSecurity http) throws Exception {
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
