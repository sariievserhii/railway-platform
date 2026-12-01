package com.railway.notification.domain;

import java.time.Instant;
import java.util.UUID;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for JPA only
@Entity
@Table(name = "notifications", indexes = {
        @Index(name = "idx_notification_reference", columnList = "category,reference")
})
public class Notification {

    public enum Category { TRIP, LINE }

    public enum Severity { INFO, WARNING, CRITICAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** id of the source event; unique so that redelivered Kafka messages are stored only once */
    @Column(nullable = false, unique = true)
    private UUID eventId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Category category;

    /** trip id or line code */
    @Column(nullable = false, length = 32)
    private String reference;

    @Column(nullable = false, length = 32)
    private String eventType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Severity severity;

    @Column(nullable = false, length = 1000)
    private String message;

    @Column(nullable = false)
    private Instant occurredAt;

    @Column(nullable = false)
    private Instant receivedAt = Instant.now();

    public Notification(UUID eventId, Category category, String reference, String eventType, Severity severity,
                        String message, Instant occurredAt) {
        this.eventId = eventId;
        this.category = category;
        this.reference = reference;
        this.eventType = eventType;
        this.severity = severity;
        this.message = message;
        this.occurredAt = occurredAt;
    }
}
