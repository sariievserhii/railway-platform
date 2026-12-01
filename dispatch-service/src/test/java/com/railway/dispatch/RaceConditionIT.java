package com.railway.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.railway.dispatch.domain.Train;
import com.railway.dispatch.service.LineClosureService;
import com.railway.dispatch.service.TripSchedulingService;
import com.railway.dispatch.service.port.LineInfo;
import com.railway.dispatch.domain.LineState;
import com.railway.support.error.BusinessRuleViolationException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Concurrency risks that are not about two writes to the same row: lock waits and races across services.
 */
class RaceConditionIT extends AbstractDispatchIT {

    @Autowired TripSchedulingService scheduling;
    @Autowired LineClosureService lineClosure;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    /**
     * A scheduler waiting for a train row lock must give up after the configured timeout (3 s), not wait forever
     * while holding a pooled DB connection: under load that is how connection pools run dry.
     */
    @Test
    void waitingForATrainLockIsBoundedByTheLockTimeout() throws Exception {
        Train train = newTrain();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService holder = Executors.newSingleThreadExecutor()) {
            Future<?> holding = holder.submit(() -> new TransactionTemplate(txManager).executeWithoutResult(s -> {
                trainRepository.lockByNumber(train.getNumber());
                locked.countDown();
                try {
                    // safety valve so the test ends even if the lock timeout is ignored; timing out here is fine
                    boolean ignored = release.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

            long start = System.nanoTime();
            assertThatThrownBy(() -> new TransactionTemplate(txManager).executeWithoutResult(
                    s -> trainRepository.lockByNumber(train.getNumber())))
                    .isInstanceOf(PessimisticLockingFailureException.class);
            Duration waited = Duration.ofNanos(System.nanoTime() - start);

            release.countDown();
            holding.get(30, TimeUnit.SECONDS);
            assertThat(waited).as("time spent waiting for the lock").isBetween(Duration.ofMillis(2500), Duration.ofSeconds(10));
        }
    }

    /**
     * Cross-service race: line-service confirms the line is OPEN, then the line is closed and dispatch processes the
     * closure event <b>before</b> the booking commits. The closure finds nothing to cancel yet, so without a guard the
     * new trip would stay SCHEDULED on a closed line forever.
     */
    @Test
    void lineClosedBetweenTheCheckAndTheBookingLeavesNoScheduledTrip() {
        String line = "RACE-1";
        given(lines.findLine(line)).willAnswer(invocation -> {
            // line-service has just answered "OPEN"... and right now the closure event is processed
            lineClosure.onLineStatusChanged(line, LineState.CLOSED, "storm", Instant.now());
            return Optional.of(new LineInfo(line, LineState.OPEN, List.of("A", "B")));
        });

        assertThatThrownBy(() -> scheduling.schedule(newTrain().getNumber(), line, Instant.now(), false))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("CLOSED");
        assertThat(jdbc.queryForObject("select count(*) from trips where line_code = ? and status = 'SCHEDULED'",
                Integer.class, line)).isZero();
    }

    /**
     * The same race on real threads, many times: a booking and a closure start together. Whichever wins the line
     * lock, the invariant must hold: no trip stays SCHEDULED on a closed line (the booking is either rejected or
     * cancelled by the closure).
     */
    @Test
    void concurrentBookingsAndClosuresNeverLeaveATripOnAClosedLine() throws Exception {
        int rounds = 15;
        int rejected = 0;
        int cancelled = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < rounds; i++) {
                String line = "STRESS-" + i;
                given(lines.findLine(line)).willReturn(Optional.of(new LineInfo(line, LineState.OPEN, List.of("A", "B"))));
                String train = newTrain().getNumber();
                CountDownLatch go = new CountDownLatch(1);

                Future<Boolean> booking = pool.submit(() -> {
                    go.await();
                    try {
                        scheduling.schedule(train, line, Instant.now(), false);
                        return true;
                    } catch (BusinessRuleViolationException e) {
                        return false; // rejected: the closure came first
                    }
                });
                Future<Integer> closure = pool.submit(() -> {
                    go.await();
                    return lineClosure.onLineStatusChanged(line, LineState.CLOSED, "storm", Instant.now());
                });
                go.countDown();

                boolean booked = booking.get(30, TimeUnit.SECONDS);
                int cancelledNow = closure.get(30, TimeUnit.SECONDS);
                if (!booked) {
                    rejected++;
                }
                cancelled += cancelledNow;
                assertThat(jdbc.queryForObject("select count(*) from trips where line_code = ? and status = 'SCHEDULED'",
                        Integer.class, line)).as("scheduled trips left on closed line %s", line).isZero();
            }
        }
        assertThat(rejected + cancelled).as("every round: booking rejected or trip cancelled").isEqualTo(rounds);
    }

    /** Kafka may redeliver an old event late: it must not undo a newer state (nor cancel anything). */
    @Test
    void anOlderEventCannotUndoANewerState() {
        String line = "STALE-1";
        given(lines.findLine(line)).willReturn(Optional.of(new LineInfo(line, LineState.OPEN, List.of("A", "B"))));
        Instant closedAt = Instant.now().minusSeconds(60);
        Instant reopenedAt = Instant.now();

        lineClosure.onLineStatusChanged(line, LineState.OPEN, "reopened", reopenedAt);           // newer, arrives first
        scheduling.schedule(newTrain().getNumber(), line, Instant.now(), false);
        int cancelled = lineClosure.onLineStatusChanged(line, LineState.CLOSED, "old", closedAt); // older, arrives late

        assertThat(cancelled).isZero();
        assertThat(jdbc.queryForObject("select state from line_states where line_code = ?", String.class, line))
                .isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("select count(*) from trips where line_code = ? and status = 'SCHEDULED'",
                Integer.class, line)).isEqualTo(1);
    }
}
