package com.railway.dispatch.service;

import java.time.Instant;

import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.domain.TripRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The dispatcher's live actions on a running or scheduled trip. Each method is load -> domain operation -> announce;
 * the rules themselves live in {@link Trip} and {@code Train}.
 * <p>
 * Concurrency: <b>optimistic</b> (@Version). Two people acting on the same trip at once is rare, so no locks are
 * taken; the later write fails with OptimisticLockingFailureException (HTTP 409) instead of overwriting.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class TripOperationsService {

    private final TripRepository trips;
    private final TripEvents events;

    public Trip depart(Long tripId) {
        Trip trip = trips.requireById(tripId);
        trip.depart(Instant.now());
        events.departed(trip);
        return trip;
    }

    public Trip reportPosition(Long tripId, String stationCode) {
        Trip trip = trips.requireById(tripId);
        trip.reportPosition(stationCode);
        events.positionReported(trip);
        return trip;
    }

    public Trip delay(Long tripId, int minutes, String reason) {
        Trip trip = trips.requireById(tripId);
        trip.addDelay(minutes);
        events.delayed(trip, minutes, reason);
        return trip;
    }

    public Trip arrive(Long tripId) {
        Trip trip = trips.requireById(tripId);
        trip.arrive(Instant.now());
        events.arrived(trip);
        return trip;
    }

    public Trip cancel(Long tripId, String reason) {
        Trip trip = trips.requireById(tripId);
        trip.cancel(reason);
        events.cancelled(trip, reason);
        return trip;
    }
}
