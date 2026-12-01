package com.railway.notification.service;

import com.railway.common.event.LineStatusEvent;
import com.railway.common.event.TripEvent;
import com.railway.notification.domain.Notification;
import com.railway.notification.domain.NotificationRepository;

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

    /** @return true if stored, false if this event was already recorded */
    public boolean record(TripEvent event) {
        return !notifications.existsByEventId(event.eventId()) && store(factory.fromTrip(event));
    }

    /** @return true if stored, false if this event was already recorded */
    public boolean record(LineStatusEvent event) {
        return !notifications.existsByEventId(event.eventId()) && store(factory.fromLine(event));
    }

    private boolean store(Notification n) {
        notifications.save(n);
        log.info("{} {} {}", n.getSeverity(), n.getEventType(), n.getMessage());
        return true;
    }
}
