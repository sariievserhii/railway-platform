package com.railway.notification.service;

import java.util.List;

import com.railway.notification.domain.Notification;
import com.railway.notification.domain.NotificationRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the notification log. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class NotificationQueryService {

    /** Upper bound for one response, so the log can't be dumped in a single request. */
    public static final int MAX_LIMIT = 500;

    private final NotificationRepository notifications;

    /** Newest first; {@code limit} is clamped to 1..MAX_LIMIT. */
    public List<Notification> latest(int limit, Notification.Severity severity) {
        var page = PageRequest.of(0, Math.clamp(limit, 1, MAX_LIMIT));
        return severity == null ? notifications.findAllByOrderByOccurredAtDesc(page)
                : notifications.findBySeverityOrderByOccurredAtDesc(severity, page);
    }

    /** Full timeline of one trip, oldest first. */
    public List<Notification> forTrip(long tripId) {
        return notifications.findByCategoryAndReferenceOrderByOccurredAt(Notification.Category.TRIP, String.valueOf(tripId));
    }

    /** Full history of one line, oldest first. */
    public List<Notification> forLine(String lineCode) {
        return notifications.findByCategoryAndReferenceOrderByOccurredAt(Notification.Category.LINE, lineCode);
    }
}
