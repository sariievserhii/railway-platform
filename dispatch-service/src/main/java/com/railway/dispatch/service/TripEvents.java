package com.railway.dispatch.service;

import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.domain.TripChange;
import com.railway.dispatch.domain.TripChanged;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Announces trip lifecycle changes. Owns the human-readable wording of each event, so the services only say
 * <i>what</i> happened. Publishes the domain event {@link TripChanged}; translating it to the published contract and
 * delivering it (via the outbox) is the job of {@code messaging.TripEventPublisher}, so nothing here knows about Kafka.
 */
@Component
@RequiredArgsConstructor
public class TripEvents {

    private final ApplicationEventPublisher publisher;

    public void scheduled(Trip trip) {
        publish(trip, TripChange.SCHEDULED, trip.origin(), "%s scheduled on %s (%s -> %s) at %s".formatted(
                trainOf(trip), trip.getLineCode(), trip.origin(), trip.destination(), trip.getScheduledDeparture()));
    }

    public void departed(Trip trip) {
        publish(trip, TripChange.DEPARTED, trip.origin(),
                "%s departed %s%s".formatted(trainOf(trip), trip.origin(), lateness(trip)));
    }

    public void positionReported(Trip trip) {
        String station = trip.getCurrentStationCode();
        publish(trip, TripChange.POSITION_UPDATED, station,
                "%s passing %s%s".formatted(trainOf(trip), station, lateness(trip)));
    }

    public void delayed(Trip trip, int addedMinutes, String reason) {
        publish(trip, TripChange.DELAYED, trip.getCurrentStationCode(), "%s delayed by %d min (total %d)%s".formatted(
                trainOf(trip), addedMinutes, trip.getDelayMinutes(), suffix(reason)));
    }

    public void arrived(Trip trip) {
        publish(trip, TripChange.ARRIVED, trip.destination(),
                "%s arrived at %s%s".formatted(trainOf(trip), trip.destination(), lateness(trip)));
    }

    public void cancelled(Trip trip, String reason) {
        publish(trip, TripChange.CANCELLED, trip.getCurrentStationCode(),
                "%s cancelled%s".formatted(trainOf(trip), suffix(reason)));
    }

    private void publish(Trip trip, TripChange change, String stationCode, String message) {
        publisher.publishEvent(new TripChanged(trip.getId(), trainOf(trip), trip.getLineCode(), change,
                stationCode, trip.getDelayMinutes(), message));
    }

    private static String trainOf(Trip trip) {
        return trip.getTrain().getNumber();
    }

    private static String lateness(Trip trip) {
        return trip.getDelayMinutes() > 0 ? " (+" + trip.getDelayMinutes() + " min)" : " on time";
    }

    private static String suffix(String reason) {
        return reason == null ? "" : ": " + reason;
    }
}
