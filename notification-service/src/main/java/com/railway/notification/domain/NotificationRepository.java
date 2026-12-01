package com.railway.notification.domain;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    boolean existsByEventId(UUID eventId);

    List<Notification> findAllByOrderByOccurredAtDesc(Pageable pageable);

    List<Notification> findBySeverityOrderByOccurredAtDesc(Notification.Severity severity, Pageable pageable);

    List<Notification> findByCategoryAndReferenceOrderByOccurredAt(Notification.Category category, String reference);
}
