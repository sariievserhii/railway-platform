package com.railway.common.event;

import java.time.Instant;
import java.util.UUID;

/** Published by dispatch-service for every change in a trip's lifecycle. */
public record TripEvent(
        UUID eventId,
        Long tripId,
        String trainNumber,
        String lineCode,
        TripEventType type,
        String stationCode,
        int delayMinutes,
        String message,
        Instant occurredAt) {

    public static TripEvent of(Long tripId, String trainNumber, String lineCode, TripEventType type,
                               String stationCode, int delayMinutes, String message) {
        return new TripEvent(UUID.randomUUID(), tripId, trainNumber, lineCode, type, stationCode,
                delayMinutes, message, Instant.now());
    }
}
