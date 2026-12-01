package com.railway.support.jpa;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/** Active in every servlet service that uses JPA (OSIV only exists there). */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "jakarta.persistence.EntityManagerFactory")
public class JpaGuardsAutoConfiguration {

    @Bean
    OpenInViewGuard openInViewGuard(Environment environment) {
        return new OpenInViewGuard(environment);
    }
}
