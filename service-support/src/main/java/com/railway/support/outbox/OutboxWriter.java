package com.railway.support.outbox;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Write side of the transactional outbox: records an event in the service's own database, inside the business
 * transaction. The change and its event commit together or not at all, which removes the dual-write problem
 * (DB committed but event lost, or event sent for a change that rolled back).
 */
public class OutboxWriter {

    private static final String INSERT = """
            insert into outbox_events (topic, message_key, payload, headers, created_at)
            values (?, ?, ?, ?, now())""";

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final TraceContextCarrier traces;

    OutboxWriter(JdbcTemplate jdbc, JsonMapper json, TraceContextCarrier traces) {
        this.jdbc = jdbc;
        this.json = json;
        this.traces = traces;
    }

    /**
     * Must run inside the transaction that makes the change being announced. MANDATORY makes that a hard rule:
     * calling it without a transaction fails instead of silently writing an event nobody committed.
     *
     * @param key Kafka message key; events with the same key keep their order (e.g. all events of one trip)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String topic, String key, Object event) {
        Map<String, String> traceHeaders = traces.capture();
        jdbc.update(INSERT, topic, key, json.writeValueAsString(event), json.writeValueAsString(traceHeaders));
    }
}
