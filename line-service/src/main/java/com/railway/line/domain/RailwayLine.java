package com.railway.line.domain;

import java.util.ArrayList;
import java.util.List;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for JPA only
@Entity
@Table(name = "railway_lines")
public class RailwayLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 16)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int maxSpeedKmh;

    @Column(nullable = false)
    private boolean electrified;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private LineStatus status = LineStatus.OPEN;

    /** false when the line was saved while station-service was unreachable (circuit breaker fallback). */
    @Column(nullable = false)
    private boolean stationsVerified;

    /**
     * LAZY on purpose: EAGER collections cause N+1 (one extra SELECT per line on every list query).
     * Repository read methods fetch stops in the same query via @EntityGraph.
     */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "line_stops", joinColumns = @JoinColumn(name = "line_id"))
    @OrderBy("stopOrder")
    private List<LineStop> stops = new ArrayList<>();

    @Version
    private long version;

    public RailwayLine(String code, String name, int maxSpeedKmh, boolean electrified) {
        this.code = code;
        this.name = name;
        this.maxSpeedKmh = maxSpeedKmh;
        this.electrified = electrified;
    }

    public void update(String name, int maxSpeedKmh, boolean electrified) {
        this.name = name;
        this.maxSpeedKmh = maxSpeedKmh;
        this.electrified = electrified;
    }

    public void replaceStops(List<LineStop> newStops, boolean verified) {
        this.stops.clear();
        this.stops.addAll(newStops);
        this.stationsVerified = verified;
    }

    /** @return the previous status */
    public LineStatus changeStatus(LineStatus newStatus) {
        LineStatus old = this.status;
        this.status = newStatus;
        return old;
    }

    public int lengthKm() {
        return stops.isEmpty() ? 0 : stops.getLast().getDistanceKm();
    }
}
