package com.railway.common.event;

import java.time.Instant;
import java.util.UUID;

/** Published by line-service whenever the operational status of a railway line changes. */
public record LineStatusEvent(
        UUID eventId,
        String lineCode,
        String lineName,
        LineStatus oldStatus,
        LineStatus newStatus,
        String reason,
        Instant occurredAt) {

    public static LineStatusEvent of(String lineCode, String lineName, LineStatus oldStatus,
                                     LineStatus newStatus, String reason) {
        return new LineStatusEvent(UUID.randomUUID(), lineCode, lineName, oldStatus, newStatus, reason, Instant.now());
    }
}
