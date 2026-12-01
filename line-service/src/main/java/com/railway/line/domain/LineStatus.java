package com.railway.line.domain;

/**
 * Operational status of a line, line-service's own model. Deliberately separate from the published Kafka contract
 * ({@code com.railway.common.event.LineStatus}): the two can evolve independently, and the mapping between them
 * lives only in the messaging adapter.
 */
public enum LineStatus {
    OPEN,
    MAINTENANCE,
    CLOSED;

    /** Only an open line may receive new trips. */
    public boolean acceptsTraffic() {
        return this == OPEN;
    }
}
