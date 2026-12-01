package com.railway.dispatch.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * What dispatch knows about a line's state, kept up to date from line-service's events. Exists mainly as a
 * <b>lock target</b>: booking a trip and processing a closure both lock this row, so they can't interleave.
 * Writes go through {@link LineAvailabilityRepository}'s upserts, never through entity setters.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for JPA only
@Entity
@Table(name = "line_states")
public class LineAvailability {

    @Id
    @Column(name = "line_code", length = 16)
    private String lineCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private LineState state;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    public boolean acceptsTraffic() {
        return state.acceptsTraffic();
    }
}
