package com.railway.support.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Transactional outbox for services that publish events. Opt in with
 * {@code @Import(OutboxConfiguration.class)} and add the {@code outbox_events} table to the service's schema
 * (see the Liquibase changeset in line-service or dispatch-service).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxConfiguration {

    @Bean
    TraceContextCarrier outboxTraceContextCarrier(ObjectProvider<Tracer> tracer, ObjectProvider<Propagator> propagator) {
        return new TraceContextCarrier(tracer.getIfAvailable(), propagator.getIfAvailable());
    }

    @Bean
    OutboxWriter outboxWriter(JdbcTemplate jdbc, JsonMapper json, TraceContextCarrier traces) {
        return new OutboxWriter(jdbc, json, traces);
    }

    @Bean
    OutboxRelay outboxRelay(JdbcTemplate jdbc, PlatformTransactionManager txManager,
                            KafkaTemplate<String, String> kafka, JsonMapper json, TraceContextCarrier traces,
                            OutboxProperties props, ObjectProvider<MeterRegistry> meters) {
        OutboxRelay relay = new OutboxRelay(jdbc, txManager, kafka, json, traces, props);
        // a growing backlog means Kafka is unreachable or the relay is stuck: alert on it
        meters.ifAvailable(registry -> Gauge.builder("railway.outbox.pending", relay, OutboxRelay::pendingCount)
                .description("Events committed to the outbox but not yet acknowledged by Kafka")
                .register(registry));
        return relay;
    }

    @Bean
    @ConditionalOnProperty(name = "railway.outbox.relay-enabled", havingValue = "true", matchIfMissing = true)
    OutboxRelayScheduler outboxRelayScheduler(OutboxRelay relay) {
        return new OutboxRelayScheduler(relay);
    }

    /** Drives the relay. Separate bean so tests (and operators) can switch the background work off. */
    static class OutboxRelayScheduler {

        private final OutboxRelay relay;

        OutboxRelayScheduler(OutboxRelay relay) {
            this.relay = relay;
        }

        @Scheduled(fixedDelayString = "${railway.outbox.poll-interval-ms:500}")
        void relay() {
            relay.publishPending();
        }

        @Scheduled(cron = "${railway.outbox.cleanup-cron:0 15 3 * * *}")
        void cleanUp() {
            relay.cleanUp();
        }
    }
}
