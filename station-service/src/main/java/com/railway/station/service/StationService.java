package com.railway.station.service;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.railway.station.domain.Station;
import com.railway.station.domain.StationDetails;
import com.railway.station.domain.StationRepository;
import com.railway.support.error.AlreadyExistsException;
import com.railway.support.error.NotFoundException;
import com.railway.support.error.StaleVersionException;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Station use cases. Transaction boundary and business rules live here; the controller only maps HTTP.
 * <p>
 * Lost-update protection is two-layered:
 * <ul>
 *   <li>the caller may pass the version it based its edit on; a mismatch -> {@link StaleVersionException}</li>
 *   <li>two transactions racing on the same row -> JPA @Version makes the later commit fail</li>
 * </ul>
 */
@Service
@Transactional
@RequiredArgsConstructor
public class StationService {

    private final StationRepository stations;

    @Transactional(readOnly = true)
    public List<Station> list(String city) {
        return city == null ? stations.findAllByOrderByCode() : stations.findByCityIgnoreCaseOrderByName(city);
    }

    /** Bulk lookup used by line-service to validate the stops of a line. */
    @Transactional(readOnly = true)
    public List<Station> findByCodes(Collection<String> codes) {
        return stations.findByCodeIn(codes);
    }

    @Transactional(readOnly = true)
    public Station get(String code) {
        return require(code);
    }

    public Station create(String code, StationDetails details) {
        if (stations.existsByCode(code)) {
            throw AlreadyExistsException.of("Station", code);
        }
        return stations.save(new Station(code, details.name(), details.city(), details.platforms(),
                details.latitude(), details.longitude()));
    }

    /**
     * @param expectedVersion the version the caller last saw; empty = unconditional update
     * @return the station with its new version (flushed, so callers can expose it, e.g. as an ETag)
     */
    public Station update(String code, Optional<Long> expectedVersion, StationDetails details) {
        Station station = require(code);
        expectedVersion.ifPresent(expected -> {
            if (expected != station.getVersion()) {
                throw new StaleVersionException("Station " + code + " was modified by someone else (current version "
                        + station.getVersion() + ")");
            }
        });
        station.update(details.name(), details.city(), details.platforms(), details.latitude(), details.longitude());
        stations.flush(); // bump @Version now so the caller sees the new version
        return station;
    }

    public Station setActive(String code, boolean active) {
        Station station = require(code);
        if (active) {
            station.activate();
        } else {
            station.deactivate();
        }
        return station;
    }

    public void delete(String code) {
        stations.delete(require(code));
    }

    private Station require(String code) {
        return stations.findByCode(code).orElseThrow(() -> NotFoundException.of("Station", code));
    }
}
