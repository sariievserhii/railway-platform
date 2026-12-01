package com.railway.support.outbox;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param relayEnabled      run the background relay (switch off only to inspect the outbox, e.g. in tests)
 * @param pollIntervalMs    how often the relay looks for unpublished events
 * @param batchSize         maximum events published per poll
 * @param sendTimeout       how long to wait for Kafka to acknowledge one event
 * @param retention         how long published events are kept (for troubleshooting) before cleanup
 * @param cleanupBatchSize  rows deleted per transaction by the cleanup: keeps each transaction short however
 *                          large the backlog, instead of one huge delete (long locks, WAL burst, bloat spike)
 */
@ConfigurationProperties("railway.outbox")
public record OutboxProperties(Boolean relayEnabled, Long pollIntervalMs, Integer batchSize, Duration sendTimeout,
                               Duration retention, Integer cleanupBatchSize) {

    public OutboxProperties {
        relayEnabled = relayEnabled == null || relayEnabled;
        pollIntervalMs = pollIntervalMs == null ? 500L : pollIntervalMs;
        batchSize = batchSize == null ? 100 : batchSize;
        sendTimeout = sendTimeout == null ? Duration.ofSeconds(10) : sendTimeout;
        retention = retention == null ? Duration.ofDays(7) : retention;
        cleanupBatchSize = cleanupBatchSize == null ? 5_000 : cleanupBatchSize;
    }
}
