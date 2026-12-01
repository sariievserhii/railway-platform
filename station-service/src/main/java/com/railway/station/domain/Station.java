package com.railway.station.domain;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for JPA only
@Entity
@Table(name = "stations")
public class Station {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private int platforms;

    private Double latitude;

    private Double longitude;

    @Column(nullable = false)
    private boolean active = true;

    /** Optimistic locking: concurrent edits of the same station -> the later commit fails instead of silently overwriting. */
    @Version
    private long version;

    public Station(String code, String name, String city, int platforms, Double latitude, Double longitude) {
        this.code = code;
        this.name = name;
        this.city = city;
        this.platforms = platforms;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public void update(String name, String city, int platforms, Double latitude, Double longitude) {
        this.name = name;
        this.city = city;
        this.platforms = platforms;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    /** Back in service: can be used as a stop again. */
    public void activate() {
        this.active = true;
    }

    /** Taken out of service (kept for history): new stops on it are rejected. */
    public void deactivate() {
        this.active = false;
    }
}
