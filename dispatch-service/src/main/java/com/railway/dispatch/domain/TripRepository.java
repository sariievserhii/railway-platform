package com.railway.dispatch.domain;

import org.jspecify.annotations.NullMarked;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.railway.support.error.NotFoundException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Fetch plans that avoid N+1:
 * <ul>
 *   <li>single trip / unpaged lists: {@code train} and {@code route} fetch-joined, 1 statement</li>
 *   <li>paged list: only the to-one {@code train} is fetch-joined, because fetch-joining a collection together with
 *       LIMIT forces Hibernate to paginate in memory. {@code route} then loads through batch fetching
 *       ({@code default_batch_fetch_size}) in one {@code IN (...)} query: page + count + 1 per page.</li>
 * </ul>
 * Verified by TripQueryCountIT.
 */
@NullMarked
public interface TripRepository extends JpaRepository<Trip, Long>, JpaSpecificationExecutor<Trip> {

    @Override
    @EntityGraph(attributePaths = {"train", "route"})
    Optional<Trip> findById(Long id);

    /** Lookup that treats absence as a business error (404). */
    default Trip requireById(Long id) {
        return findById(id).orElseThrow(() -> NotFoundException.of("Trip", id));
    }

    @Override
    @EntityGraph(attributePaths = "train")
    Page<Trip> findAll(Specification<Trip> spec, Pageable pageable);

    /** internal use (line closure): bounded by the number of scheduled trips on one line */
    @EntityGraph(attributePaths = {"train", "route"})
    List<Trip> findByLineCodeAndStatusIn(String lineCode, Collection<Trip.Status> statuses);
}
