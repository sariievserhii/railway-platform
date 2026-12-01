package com.railway.dispatch.client;

import com.railway.common.event.LineStatus;
import com.railway.dispatch.domain.LineState;

/**
 * Translates what line-service publishes (over HTTP and Kafka) into dispatch's own terms. The single place that
 * maps line-service's status to {@link LineState}; used by both the HTTP client and the Kafka listener.
 */
public final class LineContract {

    private LineContract() {
    }

    /** Exhaustive on purpose: a new status in line-service's contract won't compile until it is mapped here. */
    public static LineState toState(LineStatus status) {
        return switch (status) {
            case OPEN -> LineState.OPEN;
            case MAINTENANCE -> LineState.MAINTENANCE;
            case CLOSED -> LineState.CLOSED;
        };
    }
}
