package com.railway.dispatch;

import com.railway.support.error.BusinessRuleViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.railway.dispatch.domain.Train;
import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.domain.TripRepository;
import com.railway.dispatch.service.TripQueryService;
import com.railway.dispatch.service.TripSchedulingService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

class ConcurrencyIT extends AbstractDispatchIT {

    @Autowired TripSchedulingService scheduling;
    @Autowired TripQueryService queries;
    @Autowired TripRepository tripRepository;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    /**
     * PESSIMISTIC: 12 dispatchers try to book the same train at the same instant.
     * SELECT ... FOR UPDATE serializes them: exactly one wins, the rest see ASSIGNED and fail cleanly.
     */
    @Test
    void onlyOneOfManyConcurrentSchedulingRequestsGetsTheTrain() throws Exception {
        Train train = newTrain();
        int threads = 12;
        CountDownLatch start = new CountDownLatch(1);
        Callable<Long> schedule = () -> {
            start.await();
            return scheduling.schedule(train.getNumber(), "L1", Instant.now(), false).getId();
        };

        List<Future<Long>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(schedule));
            }
            start.countDown(); // release all threads at once
        }

        int succeeded = 0;
        List<Throwable> failures = new ArrayList<>();
        for (Future<Long> f : results) {
            try {
                f.get();
                succeeded++;
            } catch (java.util.concurrent.ExecutionException e) {
                failures.add(e.getCause());
            }
        }

        assertThat(succeeded).isEqualTo(1);
        assertThat(failures).hasSize(threads - 1)
                .allSatisfy(t -> assertThat(t).isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("ASSIGNED"));
        Integer active = jdbc.queryForObject(
                "select count(*) from trips where train_id = ? and status in ('SCHEDULED','DEPARTED')",
                Integer.class, train.getId());
        assertThat(active).isEqualTo(1);
    }

    /**
     * OPTIMISTIC: dispatcher A loads a trip and departs it, while the line-closure listener (B) cancels the same
     * trip and commits first. A's write carries a stale @Version and is rejected instead of overwriting B.
     */
    @Test
    void staleTripUpdateIsRejectedByVersionCheck() {
        Long tripId = scheduling.schedule(newTrain().getNumber(), "L1", Instant.now(), false).getId();
        TransactionTemplate txA = new TransactionTemplate(txManager);
        TransactionTemplate txB = new TransactionTemplate(txManager);
        txB.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> txA.executeWithoutResult(a -> {
            Trip seenByA = tripRepository.findById(tripId).orElseThrow();
            txB.executeWithoutResult(b -> tripRepository.findById(tripId).orElseThrow().cancel("line closed"));
            seenByA.depart(Instant.now());
        })).isInstanceOf(OptimisticLockingFailureException.class);

        Trip stored = tripRepository.findById(tripId).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(Trip.Status.CANCELLED);
        assertThat(stored.getActualDeparture()).isNull();
    }

    /** DATABASE: even raw SQL bypassing JPA cannot create a second active trip for a train. */
    @Test
    void partialUniqueIndexBlocksSecondActiveTripForSameTrain() {
        Train train = newTrain();
        scheduling.schedule(train.getNumber(), "L1", Instant.now(), false);

        assertThatThrownBy(() -> jdbc.update("""
                insert into trips (train_id, line_code, scheduled_departure, delay_minutes, status)
                values (?, 'L1', now(), 0, 'SCHEDULED')""", train.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ux_trips_one_active_per_train");
    }
}
