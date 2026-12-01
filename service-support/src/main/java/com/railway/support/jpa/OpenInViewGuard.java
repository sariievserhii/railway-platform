package com.railway.support.jpa;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;

/**
 * Refuses to start a JPA service with Open Session In View enabled, in every environment.
 * <p>
 * Why: with OSIV the persistence context stays open until the HTTP response is written, so a lazy association
 * touched while serializing silently fires extra queries (hidden N+1) and holds a DB connection for the whole
 * request. Our services end transactions in the service layer and fetch what they need with entity graphs;
 * a missed fetch must fail loudly in tests, not quietly run N queries in production.
 * <p>
 * The value is a lowest-precedence platform default (false), so any environment variable or profile could flip
 * it, and Spring only warns when the property is <i>unset</i>, never when it is set to true. Hence this guard.
 */
@RequiredArgsConstructor
public class OpenInViewGuard implements InitializingBean {

    static final String PROPERTY = "spring.jpa.open-in-view";

    private final Environment environment;

    @Override
    public void afterPropertiesSet() {
        // Spring Boot's own default is true, so "unset" counts as enabled
        if (environment.getProperty(PROPERTY, Boolean.class, true)) {
            throw new IllegalStateException(PROPERTY + " must be false in every environment (it is "
                    + environment.getProperty(PROPERTY, "unset (Spring Boot default: true)") + "). Open Session In View "
                    + "hides N+1 queries and holds DB connections for whole requests; fetch what you need in the "
                    + "service layer instead (see OpenInViewGuard).");
        }
    }
}
