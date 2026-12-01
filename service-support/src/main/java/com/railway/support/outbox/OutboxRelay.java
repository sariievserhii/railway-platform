package com.railway.support.outbox;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
 *   <li><b>Cleanup</b>: published events are kept for {@code retention}, then deleted in small batches by one
 *       replica at a time; unpublished events are never deleted (alert on their age instead).</li>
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
    private static final String COUNT_PENDING = "select count(*) from outbox_events where published_at is null";
    /** uses idx_outbox_pending: the lowest unpublished id is the oldest event still waiting for Kafka */
    private static final String OLDEST_PENDING_AGE = """
            select extract(epoch from now() - created_at) from outbox_events
            where published_at is null order by id limit 1""";

    /** arbitrary constant: "the outbox cleanup" lock, separate from the relay's so cleanup never blocks publishing (public for tests) */
    public static final long CLEANUP_LOCK_KEY = 0x0B0C_C1EAL;
    private static final String TRY_SESSION_LOCK = "select pg_try_advisory_lock(?)";
    private static final String SESSION_UNLOCK = "select pg_advisory_unlock(?)";
    /** Postgres has no DELETE ... LIMIT: pick one batch of ids through idx_outbox_published_at, delete those */
    private static final String CLEANUP_BATCH = """
            delete from outbox_events where id in (
                select id from outbox_events where published_at < ? order by published_at limit ?)""";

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
                json.readValue(rs.getString("headers"), new TypeReference<>() { })),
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

    /**
     * Deletes published events older than the retention period.
     * <ul>
     *   <li><b>In batches</b> of {@code cleanupBatchSize} rows, each committed on its own: a large backlog never
     *       becomes one long transaction (row locks, a WAL burst that delays replicas, a bloat spike).</li>
     *   <li><b>One replica at a time</b>: a session advisory lock is held for the whole run; a replica that doesn't
     *       get it skips (another one is already cleaning).</li>
     *   <li><b>Never</b> deletes unpublished events: they haven't reached Kafka yet (see
     *       {@link #oldestPendingAgeSeconds()} for alerting on those).</li>
     * </ul>
     * Must be called outside a transaction (each batch commits on its own connection).
     *
     * @return rows deleted; 0 if there was nothing to delete or another replica holds the cleanup lock
     */
    public long cleanUp() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Outbox cleanup commits batch by batch: call it outside a transaction");
        }
        Timestamp cutoff = Timestamp.from(Instant.now().minus(props.retention())); // fixed: the loop always ends
        Long deleted = jdbc.execute((ConnectionCallback<Long>) con -> {
            boolean autoCommit = con.getAutoCommit();
            con.setAutoCommit(true); // every batch is its own short transaction
            try {
                if (!advisoryLock(con, TRY_SESSION_LOCK)) {
                    log.debug("Outbox cleanup skipped: another replica is cleaning");
                    return 0L;
                }
                try {
                    long total = 0;
                    int batch;
                    do {
                        batch = deleteBatch(con, cutoff);
                        total += batch;
                    } while (batch == props.cleanupBatchSize());
                    return total;
                } finally {
                    advisoryLock(con, SESSION_UNLOCK); // also released if the connection dies (session lock)
                }
            } finally {
                con.setAutoCommit(autoCommit);
            }
        });
        long total = deleted == null ? 0 : deleted;
        if (total > 0) {
            log.info("Outbox cleanup: deleted {} published event(s) older than {} in batches of {}",
                    total, props.retention(), props.cleanupBatchSize());
        }
        return total;
    }

    private static boolean advisoryLock(Connection con, String sql) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, CLEANUP_LOCK_KEY);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    private int deleteBatch(Connection con, Timestamp cutoff) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(CLEANUP_BATCH)) {
            ps.setTimestamp(1, cutoff);
            ps.setInt(2, props.cleanupBatchSize());
            return ps.executeUpdate();
        }
    }

    public long pendingCount() {
        Long count = jdbc.queryForObject(COUNT_PENDING, Long.class);
        return count == null ? 0 : count;
    }

    /**
     * Age of the oldest event still waiting for Kafka, 0 when nothing is pending. Unlike {@link #pendingCount()}
     * it tells "busy" (many fresh events) from "stuck" (Kafka down, or an event that keeps failing and holds back
     * everything after it): alert when it exceeds a few minutes.
     */
    public double oldestPendingAgeSeconds() {
        List<Double> age = jdbc.queryForList(OLDEST_PENDING_AGE, Double.class);
        return age.isEmpty() || age.getFirst() == null ? 0 : age.getFirst();
    }
}
