package com.railway.test.jpa;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

/**
 * Measures what Hibernate actually does while a piece of code runs. Requires
 * {@code spring.jpa.properties.hibernate.generate_statistics=true} (test profile only).
 * <p>
 * How to spot N+1: run the same read with 1 row and with many rows. A correct fetch plan has the same
 * {@link Counts#statements()} for both, and zero {@link Counts#lazyFetches()}: every lazy entity or collection
 * fetch is a separate round trip, which is exactly what N+1 is made of.
 */
public final class QueryCounter {

    private final Statistics statistics;

    public QueryCounter(EntityManagerFactory emf) {
        this.statistics = emf.unwrap(SessionFactory.class).getStatistics();
        if (!statistics.isStatisticsEnabled()) {
            throw new IllegalStateException("Enable spring.jpa.properties.hibernate.generate_statistics in the test profile");
        }
    }

    public Counts measure(Runnable work) {
        statistics.clear();
        work.run();
        return new Counts(statistics.getPrepareStatementCount(),
                statistics.getEntityFetchCount(),
                statistics.getCollectionFetchCount());
    }

    /**
     * @param statements        JDBC statements prepared (selects, inserts, updates, ...)
     * @param entityFetches     lazy to-one/entity loads triggered after the main query
     * @param collectionFetches lazy collection loads triggered after the main query
     */
    public record Counts(long statements, long entityFetches, long collectionFetches) {

        public long lazyFetches() {
            return entityFetches + collectionFetches;
        }
    }
}
