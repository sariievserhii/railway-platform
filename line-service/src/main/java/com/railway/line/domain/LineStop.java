package com.railway.line.domain;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for JPA only
@Embeddable
public class LineStop {

    @Column(name = "stop_order", nullable = false)
    private int stopOrder;

    @Column(name = "station_code", nullable = false, length = 32)
    private String stationCode;

    @Column(name = "distance_km", nullable = false)
    private int distanceKm;

    public LineStop(int stopOrder, String stationCode, int distanceKm) {
        this.stopOrder = stopOrder;
        this.stationCode = stationCode;
        this.distanceKm = distanceKm;
    }
}
