package com.railway.line.config;

import com.railway.security.AuthorizationRules;
import com.railway.security.RailwaySecurityConfiguration;
import com.railway.security.Roles;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;

@Configuration(proxyBeanMethods = false)
@Import(RailwaySecurityConfiguration.class)
public class SecurityConfig {

    /** Anyone logged in can read; only network operators change lines. */
    @Bean
    AuthorizationRules lineAuthorizationRules() {
        return auth -> auth
                .requestMatchers(HttpMethod.GET, "/api/lines/**").authenticated()
                .requestMatchers("/api/lines/**").hasAnyRole(Roles.OPERATOR, Roles.ADMIN);
    }
}
