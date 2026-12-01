package com.railway.dispatch.service;

import java.util.ArrayList;
import java.util.List;

import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.domain.TripRepository;

import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Read side for trips: never changes state (command/query separation). */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class TripQueryService {

    /** Upper bound for one page, so the list endpoint can't be used to dump the table or exhaust memory. */
    public static final int MAX_PAGE_SIZE = 100;

    private final TripRepository trips;

    public Trip get(Long id) {
        return trips.requireById(id);
    }

    /**
     * Optional filters, newest first, page size clamped to 1..MAX_PAGE_SIZE.
     * <p>
     * REPEATABLE READ: the page, its total count and the batched route load run as separate statements; one snapshot
     * makes them agree (under READ COMMITTED a trip committed in between could make totalElements disagree with the
     * content). For a read-only transaction this costs nothing in PostgreSQL and can't fail with serialization errors.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Trip> list(Trip.Status status, String lineCode, String trainNumber, int page, int size) {
        List<Specification<Trip>> filters = new ArrayList<>();
        if (status != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (lineCode != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("lineCode"), lineCode));
        }
        if (trainNumber != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("train").get("number"), trainNumber));
        }
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("scheduledDeparture"), Sort.Order.desc("id")));
        Page<Trip> result = trips.findAll(Specification.allOf(filters), pageable);
        // initialize routes while the session is open: one batched IN-query for the whole page
        result.forEach(trip -> Hibernate.initialize(trip.getRoute()));
        return result;
    }
}
