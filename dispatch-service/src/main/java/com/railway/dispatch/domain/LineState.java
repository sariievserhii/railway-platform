package com.railway.dispatch.domain;

/**
 * dispatch-service's view of a line's operational state. Owned here (and persisted locally, see
 * {@link LineAvailability}), so the scheduling and closure rules don't depend on line-service's published contract;
 * the adapters translate.
 */
public enum LineState {
    OPEN,
    MAINTENANCE,
    CLOSED;

    /** Only an open line may receive new trips; trips already scheduled on any other line get cancelled. */
    public boolean acceptsTraffic() {
        return this == OPEN;
    }
}
