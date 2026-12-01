package com.railway.dispatch.domain;

import com.railway.support.error.BusinessRuleViolationException;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for JPA only
@Entity
@Table(name = "trains")
public class Train {

    public enum Type { INTERCITY, REGIONAL, SUBURBAN, FREIGHT }

    public enum Status {
        /** free to be assigned to a trip */
        AVAILABLE,
        /** assigned to a scheduled trip, not yet departed */
        ASSIGNED,
        /** running a trip */
        IN_SERVICE,
        /** taken out of service by the dispatcher */
        MAINTENANCE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 16)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Type type;

    @Column(nullable = false)
    private int capacity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.AVAILABLE;

    /**
     * Optimistic lock. Scheduling additionally takes a pessimistic row lock (see TrainRepository#lockByNumber);
     * {@code @Version} still protects every other write path (maintenance toggle, depart/arrive/cancel via Trip).
     */
    @Version
    private long version;

    public Train(String number, Type type, int capacity) {
        this.number = number;
        this.type = type;
        this.capacity = capacity;
    }

    void assign() {
        requireStatus(Status.AVAILABLE, "be assigned to a trip");
        status = Status.ASSIGNED;
    }

    void startService() {
        requireStatus(Status.ASSIGNED, "depart");
        status = Status.IN_SERVICE;
    }

    void release() {
        status = Status.AVAILABLE;
    }

    /** Dispatcher toggling between AVAILABLE and MAINTENANCE. */
    public void setMaintenance(boolean maintenance) {
        if (maintenance) {
            requireStatus(Status.AVAILABLE, "go to maintenance");
            status = Status.MAINTENANCE;
        } else {
            requireStatus(Status.MAINTENANCE, "return from maintenance");
            status = Status.AVAILABLE;
        }
    }

    private void requireStatus(Status expected, String action) {
        if (status != expected) {
            throw new BusinessRuleViolationException("Train " + number + " is " + status + " and cannot " + action);
        }
    }
}
