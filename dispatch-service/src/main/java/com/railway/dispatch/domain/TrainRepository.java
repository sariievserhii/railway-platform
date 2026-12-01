package com.railway.dispatch.domain;

import java.util.List;
import java.util.Optional;

import com.railway.support.error.NotFoundException;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface TrainRepository extends JpaRepository<Train, Long> {

    Optional<Train> findByNumber(String number);

    /** Lookup that treats absence as a business error (404), shared by every service that needs a train. */
    default Train requireByNumber(String number) {
        return findByNumber(number).orElseThrow(() -> NotFoundException.of("Train", number));
    }

    boolean existsByNumber(String number);

    List<Train> findByStatusOrderByNumber(Train.Status status);

    List<Train> findAllByOrderByNumber();

    /**
     * Pessimistic lock ({@code SELECT ... FOR UPDATE}) used when assigning a train to a trip.
     * Concurrent scheduling requests for the same train are serialized: the second one waits,
     * then sees the train as ASSIGNED and gets a clean business error (409) instead of a race.
     * The lock timeout stops a request from waiting forever behind a stuck transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select t from Train t where t.number = :number")
    Optional<Train> lockByNumber(@Param("number") String number);
}
