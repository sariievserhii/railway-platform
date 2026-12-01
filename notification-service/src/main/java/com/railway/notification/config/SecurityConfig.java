package com.railway.notification.config;

import com.railway.security.AuthorizationRules;
import com.railway.security.RailwaySecurityConfiguration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(RailwaySecurityConfiguration.class)
public class SecurityConfig {

    /** Read-only API: any authenticated user. */
    @Bean
    AuthorizationRules notificationAuthorizationRules() {
        return auth -> auth.requestMatchers("/api/notifications/**").authenticated();
    }
}
