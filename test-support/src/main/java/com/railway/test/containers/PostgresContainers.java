package com.railway.test.containers;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A real PostgreSQL for integration tests; {@code @ServiceConnection} wires the datasource automatically.
 * Use with {@code @Import(PostgresContainers.class)}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainers {

    /** Same image as compose.yaml, so tests run against what production runs. */
    public static final DockerImageName IMAGE = DockerImageName.parse("postgres:17.12-alpine");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(IMAGE);
    }
}
