package com.railway.line.messaging;

import com.railway.common.event.LineStatusEvent;
import com.railway.common.event.Topics;
import com.railway.line.domain.LineStatus;
import com.railway.line.domain.LineStatusChanged;

import com.railway.support.outbox.OutboxWriter;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Messaging adapter: the only place in line-service that knows the published contract. Translates the domain event
 * into a {@link LineStatusEvent} and writes it to the transactional outbox <b>before</b> the business transaction
 * commits: the status change and its event are stored atomically, and the outbox relay delivers the event to
 * Kafka afterwards (at least once, in order), even if Kafka was down or the service crashed right after the commit.
 */
@Component
@RequiredArgsConstructor
public class LineEventPublisher {

    private final OutboxWriter outbox;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void on(LineStatusChanged change) {
        LineStatusEvent event = toContract(change);
        outbox.append(Topics.LINE_EVENTS, event.lineCode(), event);
    }

    static LineStatusEvent toContract(LineStatusChanged change) {
        return LineStatusEvent.of(change.lineCode(), change.lineName(),
                toContract(change.oldStatus()), toContract(change.newStatus()), change.reason());
    }

    /**
     * Exhaustive on purpose (no default): adding an internal status won't compile until someone decides how it
     * is published, instead of silently leaking a value consumers don't understand.
     */
    static com.railway.common.event.LineStatus toContract(LineStatus status) {
        return switch (status) {
            case OPEN -> com.railway.common.event.LineStatus.OPEN;
            case MAINTENANCE -> com.railway.common.event.LineStatus.MAINTENANCE;
            case CLOSED -> com.railway.common.event.LineStatus.CLOSED;
        };
    }
}
