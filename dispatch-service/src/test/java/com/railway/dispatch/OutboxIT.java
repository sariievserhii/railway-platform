package com.railway.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.railway.common.event.Topics;
import com.railway.dispatch.service.TripSchedulingService;
import com.railway.support.outbox.OutboxProperties;
import com.railway.support.outbox.OutboxRelay;
import com.railway.support.outbox.OutboxWriter;
import com.railway.support.outbox.TraceContextCarrier;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * The transactional outbox guarantees. The background relay is OFF in this context, so each test decides exactly
 * when relaying happens; that also simulates "the service crashed right after committing".
 * Tracing is switched on explicitly to verify trace propagation: Spring Boot disables it in tests, and in Boot 4
 * propagation is only active when trace <i>export</i> is enabled. Export points nowhere and never flushes here.
 */
@TestPropertySource(properties = {
        "railway.outbox.relay-enabled=false",
        "management.tracing.export.enabled=true",
        "management.opentelemetry.tracing.export.otlp.endpoint=http://localhost:1/v1/traces",
        "management.opentelemetry.tracing.export.schedule-delay=1h"})
@AutoConfigureTracing
class OutboxIT extends AbstractDispatchIT {

    @Autowired TripSchedulingService scheduling;
    @Autowired OutboxWriter outbox;
    @Autowired OutboxRelay relay;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JsonMapper json;
    @Autowired KafkaContainer kafka;
    @Autowired Tracer tracer;

    @BeforeEach
    void startFromAnEmptyBacklog() {
        jdbc.update("update outbox_events set published_at = now() where published_at is null");
    }

    private long pendingFor(String key) {
        return jdbc.queryForObject("select count(*) from outbox_events where message_key = ? and published_at is null",
                Long.class, key);
    }

    private List<ConsumerRecord<String, String>> consume(String key, int expected) {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "outbox-it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"), new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.TRIP_EVENTS));
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 10_000;
            while (found.size() < expected && System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(300)).forEach(r -> {
                    if (key.equals(r.key())) {
                        found.add(r);
                    }
                });
            }
            return found;
        }
    }

    /** The original gap: the change committed, then "the service crashed" before anything reached Kafka. */
    @Test
    void committedEventSurvivesUntilTheRelayDeliversIt() {
        String tripKey = String.valueOf(scheduling.schedule(newTrain().getNumber(), "L1", Instant.now(), false).getId());

        // committed together with the trip, but nothing was sent (no relay ran: the "crash")
        assertThat(pendingFor(tripKey)).isEqualTo(1);
        assertThat(consume(tripKey, 1)).isEmpty();

        // the service comes back: the relay delivers what was committed
        assertThat(relay.publishPending()).isEqualTo(1);
        assertThat(pendingFor(tripKey)).isZero();
        assertThat(consume(tripKey, 1)).singleElement()
                .satisfies(r -> assertThat(r.value()).contains("\"type\":\"SCHEDULED\""));
    }

    @Test
    void rolledBackChangeNeverProducesAnEvent() {
        String key = "rollback-" + UUID.randomUUID();
        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            outbox.append(Topics.TRIP_EVENTS, key, Map.of("any", "event"));
            status.setRollbackOnly(); // the business change failed
        });

        assertThat(jdbc.queryForObject("select count(*) from outbox_events where message_key = ?", Long.class, key)).isZero();
    }

    @Test
    void writingAnEventOutsideATransactionIsRefused() {
        assertThatThrownBy(() -> outbox.append(Topics.TRIP_EVENTS, "no-tx", Map.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    /** Kafka fails on the second event: it must stay pending, and the third must not overtake it. */
    @Test
    void kafkaOutageKeepsEventsAndPreservesTheirOrder() {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(s -> {
            outbox.append("t", "k", Map.of("n", 1));
            outbox.append("t", "k", Map.of("n", 2));
            outbox.append("t", "k", Map.of("n", 3));
        });
        @SuppressWarnings("unchecked")
        KafkaOperations<String, String> flakyKafka = mock(KafkaOperations.class);
        CompletableFuture<SendResult<String, String>> ok = CompletableFuture.completedFuture(null);
        given(flakyKafka.send(anyString(), anyString(), anyString()))
                .willReturn(ok)                                                          // event 1
                .willReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down"))) // event 2
                .willReturn(ok);                                                         // retry: 2, then 3
        OutboxRelay relayAgainstFlakyKafka = new OutboxRelay(jdbc, txManager, flakyKafka, json,
                TraceContextCarrier.none(), new OutboxProperties(true, 500L, 100, Duration.ofSeconds(1), Duration.ofDays(7)));

        assertThat(relayAgainstFlakyKafka.publishPending()).as("first run: event 1 only").isEqualTo(1);
        assertThat(jdbc.queryForList("select attempts, last_error from outbox_events where message_key = 'k' "
                + "and published_at is null order by id")).hasSize(2)
                .first().satisfies(row -> {
                    assertThat(row.get("attempts")).isEqualTo(1);
                    assertThat((String) row.get("last_error")).contains("broker down");
                });

        assertThat(relayAgainstFlakyKafka.publishPending()).as("Kafka is back: events 2 and 3").isEqualTo(2);
        assertThat(pendingFor("k")).isZero();

        InOrder order = inOrder(flakyKafka);
        order.verify(flakyKafka).send("t", "k", "{\"n\":1}");
        order.verify(flakyKafka, org.mockito.Mockito.times(2)).send("t", "k", "{\"n\":2}");
        order.verify(flakyKafka).send("t", "k", "{\"n\":3}");
    }

    /** The trace started by the request must continue in Kafka (and so in the consumer), despite the outbox hop. */
    @Test
    void traceContextSurvivesTheOutbox() {
        Span request = tracer.nextSpan().name("simulated request").start();
        String tripKey;
        try (Tracer.SpanInScope ignored = tracer.withSpan(request)) {
            tripKey = String.valueOf(scheduling.schedule(newTrain().getNumber(), "L1", Instant.now(), false).getId());
        } finally {
            request.end();
        }

        // half 1: the trace context was captured with the event
        String storedHeaders = jdbc.queryForObject(
                "select headers from outbox_events where message_key = ? order by id desc limit 1", String.class, tripKey);
        assertThat(storedHeaders).as("trace headers stored in the outbox row").contains(request.context().traceId());

        relay.publishPending(); // half 2: later, on another thread, outside the request

        ConsumerRecord<String, String> record = consume(tripKey, 1).getFirst();
        Header traceparent = record.headers().lastHeader("traceparent");
        assertThat(traceparent).as("traceparent header on the Kafka record").isNotNull();
        assertThat(new String(traceparent.value())).contains(request.context().traceId());
    }

    @Test
    void publishedEventsAreCleanedUpAfterTheRetentionPeriod() {
        jdbc.update("""
                insert into outbox_events (topic, message_key, payload, created_at, published_at)
                values ('t', 'old', '{}', now() - interval '30 days', now() - interval '30 days'),
                       ('t', 'recent', '{}', now(), now())""");

        relay.cleanUp();

        assertThat(jdbc.queryForObject("select count(*) from outbox_events where message_key = 'old'", Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where message_key = 'recent'", Long.class)).isEqualTo(1);
    }
}
