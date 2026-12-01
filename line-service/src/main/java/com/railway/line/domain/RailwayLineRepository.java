package com.railway.line.domain;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Every read that returns lines to the API fetches {@code stops} in the same SQL statement
 * (LEFT JOIN via @EntityGraph) -> 1 query instead of 1 + N.
 */
public interface RailwayLineRepository extends JpaRepository<RailwayLine, Long> {

    @EntityGraph(attributePaths = "stops")
    @Query("select l from RailwayLine l order by l.code")
    List<RailwayLine> findAllWithStops();

    @EntityGraph(attributePaths = "stops")
    Optional<RailwayLine> findByCode(String code);

    boolean existsByCode(String code);

    @EntityGraph(attributePaths = "stops")
    List<RailwayLine> findByStatusOrderByCode(LineStatus status);

    /** The filter join ({@code s}) is separate from the fetch join, so the full stop list is still loaded. */
    @EntityGraph(attributePaths = "stops")
    @Query("select distinct l from RailwayLine l join l.stops s where s.stationCode = :stationCode order by l.code")
    List<RailwayLine> findServingStation(@Param("stationCode") String stationCode);
}
