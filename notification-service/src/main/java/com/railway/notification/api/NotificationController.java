package com.railway.notification.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.railway.notification.domain.Notification;
import com.railway.notification.service.NotificationQueryService;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** HTTP mapping only; queries live in {@link NotificationQueryService}. */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationQueryService queries;

    @GetMapping
    public List<NotificationResponse> latest(@RequestParam(defaultValue = "50") int limit,
                                             @RequestParam(required = false) Notification.Severity severity) {
        return toResponses(queries.latest(limit, severity));
    }

    @GetMapping("/trips/{tripId}")
    public List<NotificationResponse> forTrip(@PathVariable long tripId) {
        return toResponses(queries.forTrip(tripId));
    }

    @GetMapping("/lines/{lineCode}")
    public List<NotificationResponse> forLine(@PathVariable String lineCode) {
        return toResponses(queries.forLine(lineCode));
    }

    private static List<NotificationResponse> toResponses(List<Notification> notifications) {
        return notifications.stream().map(NotificationResponse::from).toList();
    }

    public record NotificationResponse(Long id, UUID eventId, Notification.Category category, String reference,
                                       String eventType, Notification.Severity severity, String message,
                                       Instant occurredAt) {
        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getEventId(), n.getCategory(), n.getReference(),
                    n.getEventType(), n.getSeverity(), n.getMessage(), n.getOccurredAt());
        }
    }
}
