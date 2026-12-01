package com.railway.dispatch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import com.railway.dispatch.api.DispatchDtos.TripResponse;
import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.domain.TripRepository;
import com.railway.dispatch.service.TripQueryService;
import com.railway.dispatch.service.TripSchedulingService;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * N+1 detection by counting the SQL statements Hibernate actually prepares.
 */
class TripQueryCountIT extends AbstractDispatchIT {

    @Autowired TripSchedulingService scheduling;
    @Autowired TripQueryService queries;
    @Autowired TripRepository tripRepository;
    @Autowired EntityManagerFactory emf;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager txManager;

    Statistics stats;
    TransactionTemplate readTx;

    @BeforeEach
    void createTrips() {
        for (int i = 0; i < 10; i++) {
            scheduling.schedule(newTrain().getNumber(), "L1", Instant.now(), false);
        }
        stats = emf.unwrap(SessionFactory.class).getStatistics();
        readTx = new TransactionTemplate(txManager);
        readTx.setReadOnly(true);
    }

    @Test
    void pagedListingCostsTheSameNumberOfStatementsForAnyPageSize() {
        stats.clear();
        List<TripResponse> small = queries.list(null, null, null, 0, 3).map(TripResponse::from).getContent();
        long statementsForSmallPage = stats.getPrepareStatementCount();

        stats.clear();
        List<TripResponse> large = queries.list(null, null, null, 0, 10).map(TripResponse::from).getContent();
        long statementsForLargePage = stats.getPrepareStatementCount();

        assertThat(small).hasSize(3);
        assertThat(large).hasSize(10);
        assertThat(statementsForLargePage)
                .as("page (trip+train) + count + one batched route query, independent of page size")
                .isEqualTo(statementsForSmallPage)
                .isLessThanOrEqualTo(3);
    }

    @Test
    void singleTripIsOneStatement() {
        Long id = queries.list(null, null, null, 0, 1).getContent().getFirst().getId();
        stats.clear();
        readTx.execute(s -> TripResponse.from(tripRepository.findById(id).orElseThrow()));
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void pageSizeIsCappedSoTheTableCannotBeDumpedInOneRequest() {
        var page = queries.list(null, null, null, 0, 1_000_000);
        assertThat(page.getSize()).isEqualTo(TripQueryService.MAX_PAGE_SIZE);
        assertThat(page.getContent()).hasSizeLessThanOrEqualTo(TripQueryService.MAX_PAGE_SIZE);

        assertThat(queries.list(null, null, null, -5, 0).getSize()).isEqualTo(1); // nonsense input is clamped
    }

    @Test
    void filtersCombine() {
        String number = newTrain().getNumber(); // own data: other tests share this database
        scheduling.schedule(number, "L1", Instant.now(), false);
        assertThat(queries.list(Trip.Status.CANCELLED, "L1", number, 0, 20).getContent()).isEmpty();
        var page = queries.list(Trip.Status.SCHEDULED, "L1", number, 0, 20);
        assertThat(page.getContent()).singleElement()
                .satisfies(t -> assertThat(t.getTrain().getNumber()).isEqualTo(number));
    }

    /**
     * The naive query (no fetch plan) needs extra round trips for train and route. With
     * hibernate.default_batch_fetch_size=50 they are batched ("where id in (...)"), so it is 1 + 2 instead of
     * 1 + 2N, but still more than the entity-graph version. Without batch fetching it would grow with N.
     */
    @Test
    void naiveQueryWithoutFetchPlanNeedsExtraRoundTrips() {
        stats.clear();

        int size = readTx.execute(s -> {
            List<Trip> trips = em.createQuery("select t from Trip t", Trip.class).getResultList();
            trips.forEach(TripResponse::from); // touches train and route
            return trips.size();
        });

        assertThat(size).isGreaterThanOrEqualTo(10);
        assertThat(stats.getPrepareStatementCount()).isGreaterThan(1);
    }
}
