package com.railway.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.railway.dispatch.domain.LineState;
import com.railway.dispatch.service.LineClosureService;
import com.railway.dispatch.service.TripOperationsService;
import com.railway.dispatch.service.TripSchedulingService;
import com.railway.dispatch.service.port.LineInfo;
import com.railway.test.jpa.QueryCounter;
import com.railway.test.jpa.QueryCounter.Counts;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * N+1 audit for the paths that load trips and then touch their train and route:
 * the dispatcher's operations and the line-closure policy (which loads many trips at once).
 */
class TripWritePathQueryIT extends AbstractDispatchIT {

    @Autowired TripSchedulingService scheduling;
    @Autowired TripOperationsService operations;
    @Autowired LineClosureService lineClosure;
    @Autowired EntityManagerFactory emf;

    QueryCounter queries;

    @BeforeEach
    void setUp() {
        queries = new QueryCounter(emf);
    }

    private Long schedule(String line) {
        return scheduling.schedule(newTrain().getNumber(), line, Instant.now(), false).getId();
    }

    private void stubLine(String code) {
        given(lines.findLine(code)).willReturn(Optional.of(new LineInfo(code, LineState.OPEN, List.of("A", "B", "C"))));
    }

    @Test
    void eachDispatcherOperationLoadsTheTripOnceAndNeverFetchesLazily() {
        Long id = schedule("L1");

        Counts depart = queries.measure(() -> operations.depart(id));
        Counts position = queries.measure(() -> operations.reportPosition(id, "VINNYTSIA"));
        Counts delay = queries.measure(() -> operations.delay(id, 5, "signal"));
        Counts arrive = queries.measure(() -> operations.arrive(id));

        for (Counts c : List.of(depart, position, delay, arrive)) {
            assertThat(c.lazyFetches()).as("lazy fetches").isZero();
        }
        // 1 select (trip + train + route) + writes for what actually changed
        assertThat(depart.statements()).as("depart: select, update trip, update train").isEqualTo(3);
        assertThat(position.statements()).as("position: select, update trip").isEqualTo(2);
        assertThat(delay.statements()).as("delay: select, update trip").isEqualTo(2);
        assertThat(arrive.statements()).as("arrive: select, update trip, update train").isEqualTo(3);
    }

    /**
     * Closing a line cancels every scheduled trip on it. Reads must stay at one query however many trips are
     * affected; only the unavoidable writes (trip + train per cancelled trip) may grow.
     */
    @Test
    void lineClosureReadsAllAffectedTripsInOneQuery() {
        stubLine("NQL-1");
        stubLine("NQL-6");
        schedule("NQL-1");
        for (int i = 0; i < 6; i++) {
            schedule("NQL-6");
        }

        Counts one = queries.measure(() -> lineClosure.onLineStatusChanged("NQL-1", LineState.CLOSED, null, Instant.now()));
        Counts six = queries.measure(() -> lineClosure.onLineStatusChanged("NQL-6", LineState.CLOSED, null, Instant.now()));

        assertThat(one.lazyFetches()).isZero();
        assertThat(six.lazyFetches()).as("lazy fetches with 6 trips (N+1 would show here)").isZero();
        // with JDBC batching, the trip updates and the train updates each go out as one batch
        assertThat(six.statements()).as("statements for 1 vs 6 affected trips").isEqualTo(one.statements());
    }
}
