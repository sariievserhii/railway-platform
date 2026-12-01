package com.railway.support.outbox;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Read side of the transactional outbox: publishes committed events to Kafka, at least once, in order.
 * <ul>
 *   <li><b>One relay at a time</b> per database (Postgres advisory lock), so replicas never publish the same
 *       events concurrently or out of order.</li>
 *   <li><b>In order</b>: events go out by id; on the first failure the batch stops, so a later event for the same
 *       key can never overtake one that failed.</li>
 *   <li><b>At least once</b>: an event is marked published only after Kafka acknowledged it. A crash in between
 *       means it is sent again, which is why every consumer must be idempotent (ours are).</li>
 * </ul>
 */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    /** arbitrary constant: "the outbox relay" lock within this service's database */
    static final long ADVISORY_LOCK_KEY = 0x0B0C_5EA1L;

    private static final String LOCK = "select pg_try_advisory_xact_lock(?)";
    private static final String PENDING = """
            select id, topic, message_key, payload, headers from outbox_events
            where published_at is null order by id limit ? for update""";
    private static final String MARK_PUBLISHED = "update outbox_events set published_at = now() where id = ?";
    private static final String MARK_FAILED =
            "update outbox_events set attempts = attempts + 1, last_error = ? where id = ?";
    private static final String CLEANUP = "delete from outbox_events where published_at < ?";
    private static final String COUNT_PENDING = "select count(*) from outbox_events where published_at is null";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final KafkaOperations<String, String> kafka;
    private final JsonMapper json;
    private final TraceContextCarrier traces;
    private final OutboxProperties props;

    public OutboxRelay(JdbcTemplate jdbc, PlatformTransactionManager txManager, KafkaOperations<String, String> kafka,
                JsonMapper json, TraceContextCarrier traces, OutboxProperties props) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.kafka = kafka;
        this.json = json;
        this.traces = traces;
        this.props = props;
    }

    private record PendingEvent(long id, String topic, String key, String payload, Map<String, String> headers) {
    }

    /** @return number of events published in this run (0 if another relay instance holds the lock) */
    public int publishPending() {
        Integer published = tx.execute(status -> {
            if (!Boolean.TRUE.equals(jdbc.queryForObject(LOCK, Boolean.class, ADVISORY_LOCK_KEY))) {
                return 0; // another replica is relaying right now
            }
            int sent = 0;
            for (PendingEvent event : loadPending()) {
                try {
                    send(event);
                    jdbc.update(MARK_PUBLISHED, event.id());
                    sent++;
                } catch (Exception e) {
                    String error = e.getClass().getSimpleName() + ": " + e.getMessage();
                    jdbc.update(MARK_FAILED, error.length() > 1000 ? error.substring(0, 1000) : error, event.id());
                    log.warn("Outbox event {} not published yet (will retry): {}", event.id(), error);
                    break; // preserve order: nothing after a failed event may overtake it
                }
            }
            return sent;
        });
        return published == null ? 0 : published;
    }

    private List<PendingEvent> loadPending() {
        return jdbc.query(PENDING, (rs, i) -> new PendingEvent(rs.getLong("id"), rs.getString("topic"),
                rs.getString("message_key"), rs.getString("payload"),
                json.readValue(rs.getString("headers"), new TypeReference<Map<String, String>>() { })),
                props.batchSize());
    }

    private void send(PendingEvent event) {
        traces.continueTrace(event.headers(), "outbox publish " + event.topic(), () -> {
            try {
                return kafka.send(event.topic(), event.key(), event.payload())
                        .get(props.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while publishing", e);
            } catch (Exception e) {
                throw new IllegalStateException(e.getCause() != null ? e.getCause() : e);
            }
        });
    }

    /** Deletes published events older than the retention period. */
    public int cleanUp() {
        return jdbc.update(CLEANUP, java.sql.Timestamp.from(Instant.now().minus(props.retention())));
    }

    public long pendingCount() {
        Long count = jdbc.queryForObject(COUNT_PENDING, Long.class);
        return count == null ? 0 : count;
    }
}
