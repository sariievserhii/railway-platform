package com.railway.notification.service;

import com.railway.common.event.LineStatusEvent;
import com.railway.common.event.TripEvent;
import com.railway.notification.domain.Notification;
import com.railway.notification.domain.NotificationRepository;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores notifications for incoming railway events, exactly once per event id. Kafka delivers at least once,
 * so duplicates are expected and silently skipped (the unique constraint on event_id backs this up).
 */
@Service
@Transactional
@Slf4j
@RequiredArgsConstructor
public class NotificationRecorder {

    private final NotificationRepository notifications;
    private final NotificationFactory factory;

    /** Stores the notification unless this event was already recorded (Kafka redelivers at least once). */
    public void record(TripEvent event) {
        if (isNew(event.eventId())) {
            store(factory.fromTrip(event));
        }
    }

    /** Stores the notification unless this event was already recorded (Kafka redelivers at least once). */
    public void record(LineStatusEvent event) {
        if (isNew(event.eventId())) {
            store(factory.fromLine(event));
        }
    }

    private boolean isNew(UUID eventId) {
        boolean seen = notifications.existsByEventId(eventId);
        if (seen) {
            log.debug("event {} already recorded, ignoring redelivery", eventId);
        }
        return !seen;
    }

    private void store(Notification n) {
        notifications.save(n);
        log.info("{} {} {}", n.getSeverity(), n.getEventType(), n.getMessage());
    }
}
