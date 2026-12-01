package com.railway.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.railway.common.event.LineStatus;
import com.railway.common.event.LineStatusEvent;
import com.railway.common.event.TripEvent;
import com.railway.common.event.TripEventType;
import com.railway.notification.domain.Notification;
import com.railway.notification.domain.Notification.Category;
import com.railway.notification.domain.Notification.Severity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The notification rules, tested without Spring, Kafka or a database. */
class NotificationFactoryTest {

    private final NotificationFactory factory = new NotificationFactory();

    private static TripEvent trip(TripEventType type, int delay) {
        return TripEvent.of(7L, "IC-743", "L1", type, "LVIV", delay, "msg");
    }

    @ParameterizedTest(name = "{0} with {1} min delay -> {2}")
    @CsvSource({
            "SCHEDULED,        0, INFO",
            "DEPARTED,         0, INFO",
            "DEPARTED,         5, WARNING",
            "POSITION_UPDATED, 12, WARNING",
            "ARRIVED,          0, INFO",
            "DELAYED,          29, WARNING",
            "DELAYED,          30, CRITICAL",
            "CANCELLED,        0, CRITICAL"})
    void tripSeverity(TripEventType type, int delay, Severity expected) {
        assertThat(factory.fromTrip(trip(type, delay)).getSeverity()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"OPEN, INFO", "MAINTENANCE, WARNING", "CLOSED, CRITICAL"})
    void lineSeverity(LineStatus status, Severity expected) {
        assertThat(factory.fromLine(LineStatusEvent.of("L2", "Kyiv - Odesa", LineStatus.OPEN, status, null))
                .getSeverity()).isEqualTo(expected);
    }

    @Test
    void tripNotificationIsKeyedByTripAndPrefixedWithLine() {
        TripEvent event = trip(TripEventType.ARRIVED, 0);
        Notification n = factory.fromTrip(event);

        assertThat(n.getCategory()).isEqualTo(Category.TRIP);
        assertThat(n.getReference()).isEqualTo("7");
        assertThat(n.getEventId()).isEqualTo(event.eventId());
        assertThat(n.getMessage()).isEqualTo("[L1] msg");
    }

    @Test
    void lineMessageIncludesReasonOnlyWhenGiven() {
        assertThat(factory.fromLine(LineStatusEvent.of("L2", "Kyiv - Odesa", LineStatus.OPEN, LineStatus.CLOSED, "flood"))
                .getMessage()).isEqualTo("Line L2 (Kyiv - Odesa) is now CLOSED: flood");
        assertThat(factory.fromLine(LineStatusEvent.of("L2", "Kyiv - Odesa", LineStatus.CLOSED, LineStatus.OPEN, null))
                .getMessage()).isEqualTo("Line L2 (Kyiv - Odesa) is now OPEN");
    }
}
