package com.railway.dispatch.domain;

import com.railway.support.error.BusinessRuleViolationException;
import com.railway.support.error.InvalidRequestException;

import java.time.Instant;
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
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * One run of a train along a line. Lifecycle:
 * <pre>SCHEDULED -> DEPARTED -> ARRIVED, SCHEDULED|DEPARTED -> CANCELLED</pre>
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for JPA only
@Entity
@Table(name = "trips")
public class Trip {

    public enum Status { SCHEDULED, DEPARTED, ARRIVED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** LAZY + @EntityGraph in TripRepository: avoids one extra SELECT per trip when listing (N+1). */
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Train train;

    @Column(nullable = false, length = 16)
    private String lineCode;

    /** Station codes in travel direction, copied from line-service when the trip is scheduled. */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "trip_route", joinColumns = @JoinColumn(name = "trip_id"))
    @OrderColumn(name = "stop_index")
    @Column(name = "station_code", length = 32)
    private List<String> route = new ArrayList<>();

    @Column(nullable = false)
    private Instant scheduledDeparture;

    private Instant actualDeparture;

    private Instant actualArrival;

    @Column(length = 32)
    private String currentStationCode;

    @Column(nullable = false)
    private int delayMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.SCHEDULED;

    private String cancelReason;

    /**
     * Optimistic lock: two dispatchers (or the dispatcher and the line-closure Kafka listener) acting on the
     * same trip at once -> the second commit fails with OptimisticLockingFailureException instead of
     * overwriting the first (e.g. "departed" silently replaced by "cancelled").
     */
    @Version
    private long version;

    public Trip(Train train, String lineCode, List<String> route, Instant scheduledDeparture) {
        if (route.size() < 2) {
            throw new InvalidRequestException("A trip route needs at least 2 stations");
        }
        train.assign();
        this.train = train;
        this.lineCode = lineCode;
        this.route.addAll(route);
        this.scheduledDeparture = scheduledDeparture;
        this.currentStationCode = route.getFirst();
    }

    public void depart(Instant at) {
        requireStatus(Status.SCHEDULED, "depart");
        train.startService();
        this.status = Status.DEPARTED;
        this.actualDeparture = at;
        long late = java.time.Duration.between(scheduledDeparture, at).toMinutes();
        this.delayMinutes = (int) Math.max(0, late);
    }

    public void reportPosition(String stationCode) {
        requireStatus(Status.DEPARTED, "report a position");
        int current = route.indexOf(currentStationCode);
        int next = route.indexOf(stationCode);
        if (next < 0) {
            throw new InvalidRequestException("Station " + stationCode + " is not on the route of trip " + id);
        }
        if (next <= current) {
            throw new BusinessRuleViolationException("Trip " + id + " already passed " + stationCode);
        }
        this.currentStationCode = stationCode;
    }

    public void addDelay(int minutes) {
        if (minutes <= 0) {
            throw new InvalidRequestException("Delay must be positive");
        }
        if (status != Status.SCHEDULED && status != Status.DEPARTED) {
            throw new BusinessRuleViolationException("Trip " + id + " is " + status + " and cannot be delayed");
        }
        this.delayMinutes += minutes;
    }

    public void arrive(Instant at) {
        requireStatus(Status.DEPARTED, "arrive");
        this.status = Status.ARRIVED;
        this.actualArrival = at;
        this.currentStationCode = route.getLast();
        train.release();
    }

    public void cancel(String reason) {
        if (status != Status.SCHEDULED && status != Status.DEPARTED) {
            throw new BusinessRuleViolationException("Trip " + id + " is " + status + " and cannot be cancelled");
        }
        this.status = Status.CANCELLED;
        this.cancelReason = reason;
        train.release();
    }

    private void requireStatus(Status expected, String action) {
        if (status != expected) {
            throw new BusinessRuleViolationException("Trip " + id + " is " + status + " and cannot " + action);
        }
    }

    public String origin() { return route.getFirst(); }
    public String destination() { return route.getLast(); }
}
