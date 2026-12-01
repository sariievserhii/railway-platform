package com.railway.observability;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

class RailwayDefaultsEnvironmentPostProcessorTest {

    private final RailwayDefaultsEnvironmentPostProcessor processor = new RailwayDefaultsEnvironmentPostProcessor();

    @Test
    void defaultsApplyWhenTheServiceSaysNothing() {
        StandardEnvironment env = new StandardEnvironment();

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("management.observations.enable.spring.security")).isEqualTo("false");
        assertThat(env.getProperty("management.otlp.metrics.export.step")).isEqualTo("30s");
    }

    @Test
    void anythingTheServiceConfiguresWinsOverTheDefaults() {
        StandardEnvironment env = new StandardEnvironment();
        // stands in for the service's application.yml, which Spring Boot loads before this processor runs
        env.getPropertySources().addLast(new MapPropertySource("applicationConfig",
                Map.of("management.otlp.metrics.export.step", "5s")));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("management.otlp.metrics.export.step")).isEqualTo("5s");
        assertThat(env.getPropertySources().stream().toList().getLast().getName())
                .startsWith(RailwayDefaultsEnvironmentPostProcessor.SOURCE_PREFIX);
    }

    @Test
    void placeholdersInDefaultsStillResolveFromTheEnvironment() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("env", Map.of("OTLP_ENDPOINT", "http://apm:8200")));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("management.opentelemetry.tracing.export.otlp.endpoint"))
                .isEqualTo("http://apm:8200/v1/traces");
    }

    @Test
    void runsAfterSpringBootLoadedApplicationYml() {
        assertThat(processor.getOrder()).isEqualTo(org.springframework.core.Ordered.LOWEST_PRECEDENCE);
    }
}
