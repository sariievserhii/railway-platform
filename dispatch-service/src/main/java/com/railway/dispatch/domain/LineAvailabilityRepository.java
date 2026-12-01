package com.railway.dispatch.domain;

import java.time.Instant;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

/**
 * The line-state row both sides synchronize on. Both always lock it <b>before</b> any train row (same order
 * everywhere), so booking and closure can block each other but never deadlock.
 */
public interface LineAvailabilityRepository extends JpaRepository<LineAvailability, String> {

    /**
     * Closure side: store a state from line-service's event (row lock, exclusive).
     * An event older than what is already stored is ignored, so a late redelivery can't undo a newer state.
     *
     * @return 1 if applied, 0 if ignored as stale
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into line_states (line_code, state, changed_at) values (:lineCode, :state, :changedAt)
            on conflict (line_code) do update set state = excluded.state, changed_at = excluded.changed_at
            where line_states.changed_at <= excluded.changed_at""")
    int recordState(@Param("lineCode") String lineCode, @Param("state") String state, @Param("changedAt") Instant changedAt);

    /**
     * Booking side, step 1: make sure there is a row to lock. A line that never changed state since dispatch started
     * listening has no row yet; it is registered as OPEN with the oldest possible timestamp, so any real event wins.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into line_states (line_code, state, changed_at)
            values (:lineCode, 'OPEN', timestamp with time zone '1970-01-01 00:00:00+00')
            on conflict (line_code) do nothing""")
    void registerIfUnknown(@Param("lineCode") String lineCode);

    /**
     * Booking side, step 2: read the state with a shared lock ({@code FOR SHARE}). Many bookings on the same line can
     * hold it together; a closure has to wait for them, and they have to wait for a closure in progress.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select l from LineAvailability l where l.lineCode = :lineCode")
    Optional<LineAvailability> lockForBooking(@Param("lineCode") String lineCode);
}
