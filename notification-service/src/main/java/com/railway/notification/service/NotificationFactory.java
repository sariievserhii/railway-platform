package com.railway.notification.service;

import com.railway.common.event.LineStatus;
import com.railway.common.event.LineStatusEvent;
import com.railway.common.event.TripEvent;
import com.railway.notification.domain.Notification;
import com.railway.notification.domain.Notification.Category;
import com.railway.notification.domain.Notification.Severity;

import org.springframework.stereotype.Component;

/**
 * The notification rules: how severe an event is and how it is worded. Pure (no I/O), so every rule is
 * unit-testable in isolation and can change without touching Kafka or the database code.
 */
@Component
public class NotificationFactory {

    /** a delay at or above this is critical for passengers */
    static final int CRITICAL_DELAY_MINUTES = 30;

    public Notification fromTrip(TripEvent e) {
        return new Notification(e.eventId(), Category.TRIP, String.valueOf(e.tripId()), e.type().name(),
                severityOf(e), "[%s] %s".formatted(e.lineCode(), e.message()), e.occurredAt());
    }

    public Notification fromLine(LineStatusEvent e) {
        String message = "Line %s (%s) is now %s%s".formatted(e.lineCode(), e.lineName(), e.newStatus(),
                e.reason() == null ? "" : ": " + e.reason());
        return new Notification(e.eventId(), Category.LINE, e.lineCode(), "LINE_" + e.newStatus(),
                severityOf(e.newStatus()), message, e.occurredAt());
    }

    Severity severityOf(TripEvent e) {
        return switch (e.type()) {
            case CANCELLED -> Severity.CRITICAL;
            case DELAYED -> e.delayMinutes() >= CRITICAL_DELAY_MINUTES ? Severity.CRITICAL : Severity.WARNING;
            case SCHEDULED, DEPARTED, POSITION_UPDATED, ARRIVED -> e.delayMinutes() > 0 ? Severity.WARNING : Severity.INFO;
        };
    }

    Severity severityOf(LineStatus status) {
        return switch (status) {
            case OPEN -> Severity.INFO;
            case MAINTENANCE -> Severity.WARNING;
            case CLOSED -> Severity.CRITICAL;
        };
    }
}
