package com.railway.dispatch.service;

import java.time.Instant;
import java.util.List;

import com.railway.dispatch.domain.LineAvailabilityRepository;
import com.railway.dispatch.domain.LineState;
import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.domain.TripRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dispatch's policy when line-service changes a line's status: once a line stops accepting traffic, every trip
 * still <i>scheduled</i> on it is cancelled. Trips already under way are left to the dispatcher.
 * <p>
 * Concurrency:
 * <ul>
 *   <li>The new state is recorded first, which locks the line's row (same lock order as
 *       {@link TripSchedulingService}). A booking in progress finishes first and its trip is then found and
 *       cancelled; a later booking waits for us and is rejected.</li>
 *   <li>Events carry their time; an older (redelivered) event than the state already known is ignored, so it
 *       can neither undo a newer state nor cancel trips for a closure that has since been lifted.</li>
 *   <li>A concurrent change to one of the trips (optimistic lock conflict) fails the whole transaction; Kafka
 *       re-delivers the event and the retry works on fresh data.</li>
 * </ul>
 */
@Service
@Transactional
@RequiredArgsConstructor
public class LineClosureService {

    private final TripRepository trips;
    private final LineAvailabilityRepository lineStates;
    private final TripEvents events;

    /** @return number of trips cancelled */
    public int onLineStatusChanged(String lineCode, LineState newState, String reason, Instant changedAt) {
        boolean applied = lineStates.recordState(lineCode, newState.name(), changedAt) > 0;
        if (!applied || newState.acceptsTraffic()) {
            return 0; // stale event, or the line is usable: nothing to cancel
        }
        String cancelReason = "Line " + lineCode + " is " + newState + (reason == null ? "" : ": " + reason);
        List<Trip> affected = trips.findByLineCodeAndStatusIn(lineCode, List.of(Trip.Status.SCHEDULED));
        for (Trip trip : affected) {
            trip.cancel(cancelReason);
            events.cancelled(trip, cancelReason);
        }
        return affected.size();
    }
}
