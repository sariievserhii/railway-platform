package com.railway.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.railway.dispatch.domain.LineState;
import com.railway.dispatch.domain.Train;
import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.service.LineClosureService;
import com.railway.dispatch.service.TripOperationsService;
import com.railway.dispatch.service.TripQueryService;
import com.railway.dispatch.service.TripSchedulingService;
import com.railway.dispatch.service.port.LineInfo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The policy behind "line closed -> scheduled trips cancelled" (previously only verified by hand). */
class LineClosureIT extends AbstractDispatchIT {

    /** lines no other test uses, so counts are exact; one per test, because dispatch now remembers closures */
    private static final String LINE = "LC9";
    private static final String REOPENED_LINE = "LC9-R";

    @Autowired LineClosureService lineClosure;
    @Autowired TripSchedulingService scheduling;
    @Autowired TripOperationsService operations;
    @Autowired TripQueryService queries;

    @BeforeEach
    void stubOwnLine() {
        given(lines.findLine(LINE)).willReturn(Optional.of(new LineInfo(LINE, LineState.OPEN, List.of("A", "B"))));
        given(lines.findLine(REOPENED_LINE)).willReturn(
                Optional.of(new LineInfo(REOPENED_LINE, LineState.OPEN, List.of("A", "B"))));
    }

    @Test
    void closingALineCancelsOnlyItsScheduledTripsAndReleasesTheirTrains() {
        Train waiting = newTrain();
        Train running = newTrain();
        Long scheduledId = scheduling.schedule(waiting.getNumber(), LINE, Instant.now(), false).getId();
        Long departedId = scheduling.schedule(running.getNumber(), LINE, Instant.now(), false).getId();
        operations.depart(departedId);

        int cancelled = lineClosure.onLineStatusChanged(LINE, LineState.CLOSED, "bridge repair", Instant.now());

        assertThat(cancelled).isEqualTo(1);
        Trip scheduled = queries.get(scheduledId);
        assertThat(scheduled.getStatus()).isEqualTo(Trip.Status.CANCELLED);
        assertThat(scheduled.getCancelReason()).isEqualTo("Line LC9 is CLOSED: bridge repair");
        assertThat(trainRepository.requireByNumber(waiting.getNumber()).getStatus()).isEqualTo(Train.Status.AVAILABLE);
        // a trip already under way is left to the dispatcher
        assertThat(queries.get(departedId).getStatus()).isEqualTo(Trip.Status.DEPARTED);
        // and dispatch now remembers the closure: new bookings on this line are refused
        assertThatThrownBy(() -> scheduling.schedule(newTrain().getNumber(), LINE, Instant.now(), false))
                .isInstanceOf(com.railway.support.error.BusinessRuleViolationException.class)
                .hasMessageContaining("CLOSED");
    }

    @Test
    void reopeningALineCancelsNothing() {
        Long id = scheduling.schedule(newTrain().getNumber(), REOPENED_LINE, Instant.now(), false).getId();

        assertThat(lineClosure.onLineStatusChanged(REOPENED_LINE, LineState.OPEN, null, Instant.now())).isZero();
        assertThat(queries.get(id).getStatus()).isEqualTo(Trip.Status.SCHEDULED);
    }
}
