package com.railway.dispatch.messaging;

import com.railway.common.event.Topics;
import com.railway.common.event.TripEvent;
import com.railway.common.event.TripEventType;
import com.railway.dispatch.domain.TripChange;
import com.railway.dispatch.domain.TripChanged;
import com.railway.support.outbox.OutboxWriter;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Messaging adapter: the only place in dispatch-service that turns its domain events into the published
 * {@link TripEvent} contract. Writes them to the transactional outbox <b>before</b> the business transaction
 * commits, so the trip change and its event are stored atomically; the outbox relay then delivers them to Kafka
 * (at least once, in order). Keyed by trip id, so all events of one trip keep their order.
 */
@Component
@RequiredArgsConstructor
public class TripEventPublisher {

    private final OutboxWriter outbox;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void on(TripChanged change) {
        TripEvent event = toContract(change);
        outbox.append(Topics.TRIP_EVENTS, String.valueOf(event.tripId()), event);
    }

    static TripEvent toContract(TripChanged change) {
        return TripEvent.of(change.tripId(), change.trainNumber(), change.lineCode(), toContract(change.change()),
                change.stationCode(), change.delayMinutes(), change.message());
    }

    /** Exhaustive on purpose: a new kind of change won't compile until someone decides how it is published. */
    static TripEventType toContract(TripChange change) {
        return switch (change) {
            case SCHEDULED -> TripEventType.SCHEDULED;
            case DEPARTED -> TripEventType.DEPARTED;
            case POSITION_UPDATED -> TripEventType.POSITION_UPDATED;
            case DELAYED -> TripEventType.DELAYED;
            case ARRIVED -> TripEventType.ARRIVED;
            case CANCELLED -> TripEventType.CANCELLED;
        };
    }
}
