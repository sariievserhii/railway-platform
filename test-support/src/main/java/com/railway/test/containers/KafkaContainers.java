package com.railway.test.containers;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A real Kafka broker for integration tests; {@code @ServiceConnection} wires producers and consumers.
 * Use with {@code @Import(KafkaContainers.class)}. Tests that talk to the broker directly should autowire the
 * {@link KafkaContainer} bean for its address: {@code KafkaProperties} still holds the yml default, which may
 * point at a local dev broker.
 */
@TestConfiguration(proxyBeanMethods = false)
public class KafkaContainers {

    /** Same image as compose.yaml. */
    public static final DockerImageName IMAGE = DockerImageName.parse("apache/kafka:4.1.2");

    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
        return new KafkaContainer(IMAGE);
    }
}
