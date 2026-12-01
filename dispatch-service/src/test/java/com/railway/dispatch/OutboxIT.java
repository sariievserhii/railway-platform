package com.railway.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.railway.common.event.Topics;
import com.railway.dispatch.service.TripSchedulingService;
import com.railway.support.outbox.OutboxProperties;
import com.railway.support.outbox.OutboxRelay;
import com.railway.support.outbox.OutboxWriter;
import com.railway.support.outbox.TraceContextCarrier;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.TimeGauge;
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
        Long count = jdbc.queryForObject("select count(*) from outbox_events where message_key = ? and published_at is null",
                Long.class, key);
        return count == null ? 0 : count; // count(*) always returns a row; the null check only satisfies the API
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
                TraceContextCarrier.none(), new OutboxProperties(true, 500L, 100, Duration.ofSeconds(1), Duration.ofDays(7), 5_000));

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
    void publishedEventsAreCleanedUpAfterTheRetentionPeriodButUnpublishedOnesNever() {
        jdbc.update("""
                insert into outbox_events (topic, message_key, payload, created_at, published_at)
                values ('t', 'old', '{}', now() - interval '30 days', now() - interval '30 days'),
                       ('t', 'recent', '{}', now(), now()),
                       ('t', 'old-unpublished', '{}', now() - interval '30 days', null)""");

        relay.cleanUp();

        assertThat(countByKey("old")).isZero();
        assertThat(countByKey("recent")).isEqualTo(1);
        // never reached Kafka: deleting it would lose the event, however old it is
        assertThat(countByKey("old-unpublished")).isEqualTo(1);
    }

    @Test
    void cleanupWorksThroughALargeBacklogInSmallBatches() {
        jdbc.update("""
                insert into outbox_events (topic, message_key, payload, created_at, published_at)
                select 't', 'backlog', '{}', now() - interval '30 days', now() - interval '30 days'
                from generate_series(1, 10)""");
        OutboxRelay smallBatches = relayWithSmallCleanupBatches(); // 10 rows need 3 batches: 4 + 4 + 2

        assertThat(smallBatches.cleanUp()).isGreaterThanOrEqualTo(10);
        // one batch alone would have left 6: everything gone proves the loop
        assertThat(countByKey("backlog")).isZero();
    }

    @Test
    void onlyOneReplicaCleansAtATime() throws Exception {
        jdbc.update("""
                insert into outbox_events (topic, message_key, payload, created_at, published_at)
                values ('t', 'contended', '{}', now() - interval '30 days', now() - interval '30 days')""");

        // "another replica" is cleaning right now: it holds the cleanup lock on its own connection
        DataSource dataSource = Objects.requireNonNull(jdbc.getDataSource());
        try (Connection otherReplica = dataSource.getConnection()) {
            advisory(otherReplica, "select pg_advisory_lock(?)");
            try {
                assertThat(relay.cleanUp()).as("skipped while the lock is taken").isZero();
                assertThat(countByKey("contended")).isEqualTo(1);
            } finally {
                // explicitly: a pooled connection's session (and its lock) outlives close()
                advisory(otherReplica, "select pg_advisory_unlock(?)");
            }
        }

        relay.cleanUp();
        assertThat(countByKey("contended")).isZero();
    }

    @Test
    void cleanupRefusesToRunInsideATransaction() {
        assertThatThrownBy(() -> new TransactionTemplate(txManager).executeWithoutResult(s -> relay.cleanUp()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("outside a transaction");
    }

    @Test
    void ageOfTheOldestPendingEventRevealsAStuckBacklog(@Autowired MeterRegistry meters) {
        assertThat(relay.oldestPendingAgeSeconds()).as("nothing pending").isZero();

        jdbc.update("""
                insert into outbox_events (topic, message_key, payload, created_at)
                values ('t', 'stuck', '{}', now() - interval '10 minutes'),
                       ('t', 'fresh', '{}', now())""");

        // the fresh event doesn't hide the stuck one: the age is the OLDEST event's
        assertThat(relay.oldestPendingAgeSeconds()).isBetween(600.0, 660.0);
        TimeGauge gauge = meters.get("railway.outbox.pending.oldest.age").timeGauge();
        assertThat(gauge.value(TimeUnit.SECONDS)).isBetween(600.0, 660.0);
    }

    private static void advisory(Connection con, String sql) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, OutboxRelay.CLEANUP_LOCK_KEY);
            ps.execute();
        }
    }

    private long countByKey(String key) {
        Long count = jdbc.queryForObject("select count(*) from outbox_events where message_key = ?", Long.class, key);
        return count == null ? 0 : count;
    }

    private static final int SMALL_CLEANUP_BATCH = 4;

    private OutboxRelay relayWithSmallCleanupBatches() {
        return new OutboxRelay(jdbc, txManager, mock(), json, TraceContextCarrier.none(),
                new OutboxProperties(true, 500L, 100, Duration.ofSeconds(1), Duration.ofDays(7), SMALL_CLEANUP_BATCH));
    }
}
