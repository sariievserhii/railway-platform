package com.railway.dispatch.domain;

/**
 * Domain event: a trip changed. Raised by the service layer; how (and whether) it leaves the service is the
 * messaging adapter's decision, exactly like {@code LineStatusChanged} in line-service.
 */
public record TripChanged(Long tripId, String trainNumber, String lineCode, TripChange change, String stationCode,
                          int delayMinutes, String message) {
}
