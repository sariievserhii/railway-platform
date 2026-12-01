package com.railway.dispatch.config;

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

    /** Read: anyone logged in. Train fleet and trip operations: dispatchers (and admins). */
    @Bean
    AuthorizationRules dispatchAuthorizationRules() {
        return auth -> auth
                .requestMatchers(HttpMethod.GET, "/api/trains/**", "/api/trips/**").authenticated()
                .requestMatchers("/api/trains/**", "/api/trips/**").hasAnyRole(Roles.DISPATCHER, Roles.ADMIN);
    }
}
