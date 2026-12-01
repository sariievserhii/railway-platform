package com.railway.observability;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Connects the {@code OTEL} Logback appender (declared in logback-spring.xml) to Spring Boot's
 * OpenTelemetry SDK, so every log line is exported via OTLP together with its traceId/spanId.
 */
@AutoConfiguration
public class OpenTelemetryLogbackAutoConfiguration {

    @Bean
    InitializingBean openTelemetryLogbackAppenderInstaller(ObjectProvider<OpenTelemetry> openTelemetry) {
        return () -> openTelemetry.ifAvailable(OpenTelemetryAppender::install);
    }
}
