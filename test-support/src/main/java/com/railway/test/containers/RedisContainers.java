package com.railway.test.containers;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A real Redis for integration tests (the gateway's shared rate-limit state); {@code @ServiceConnection} wires
 * Spring Data Redis. Use with {@code @Import(RedisContainers.class)}. Plain TCP here: TLS is a deployment concern
 * configured in compose.yaml.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedisContainers {

    /** Same image as compose.yaml. */
    public static final DockerImageName IMAGE = DockerImageName.parse("redis:8.10.3-alpine");

    @Bean
    @ServiceConnection(name = "redis")
    @SuppressWarnings("resource") // a Spring bean: the context stops and closes the container on shutdown
    GenericContainer<?> redis() {
        return new GenericContainer<>(IMAGE).withExposedPorts(6379);
    }
}
