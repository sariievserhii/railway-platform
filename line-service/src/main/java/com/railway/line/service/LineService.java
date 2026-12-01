package com.railway.line.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import com.railway.line.domain.LineStatus;
import com.railway.line.domain.LineStatusChanged;
import com.railway.line.domain.LineStop;
import com.railway.line.domain.RailwayLine;
import com.railway.line.domain.RailwayLineRepository;
import com.railway.line.service.port.StationDirectory;
import com.railway.line.service.port.StationVerification;
import com.railway.support.error.AlreadyExistsException;
import com.railway.support.error.InvalidReferenceException;
import com.railway.support.error.InvalidRequestException;
import com.railway.support.error.NotFoundException;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Line use cases. Depends only on its own abstractions: the repository, the {@link StationDirectory} port and
 * {@link LineDefinition} as input (no web DTOs, no HTTP client).
 */
@Service
@Transactional(readOnly = true)
public class LineService {

    private final RailwayLineRepository repository;
    private final StationDirectory stations;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public LineService(RailwayLineRepository repository, StationDirectory stations, ApplicationEventPublisher events,
                       PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.stations = stations;
        this.events = events;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public List<RailwayLine> findAll(LineStatus status) {
        return status == null ? repository.findAllWithStops() : repository.findByStatusOrderByCode(status);
    }

    public List<RailwayLine> findServingStation(String stationCode) {
        return repository.findServingStation(stationCode);
    }

    public RailwayLine get(String code) {
        return repository.findByCode(code).orElseThrow(() -> NotFoundException.of("Line", code));
    }

    /** The remote station check runs first, outside any DB transaction; only then a short write transaction. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public RailwayLine create(LineDefinition definition) {
        ValidatedStops stops = validateStops(definition.stops());
        return tx.execute(status -> {
            if (repository.existsByCode(definition.code())) {
                throw AlreadyExistsException.of("Line", definition.code());
            }
            RailwayLine line = new RailwayLine(definition.code(), definition.name(), definition.maxSpeedKmh(),
                    definition.electrified());
            line.replaceStops(stops.stops(), stops.verified());
            return repository.save(line);
        });
    }

    /** Redefines an existing line; {@code code} identifies it (the code inside the definition is not used). */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public RailwayLine update(String code, LineDefinition definition) {
        ValidatedStops stops = validateStops(definition.stops());
        return tx.execute(status -> {
            RailwayLine line = get(code);
            line.update(definition.name(), definition.maxSpeedKmh(), definition.electrified());
            line.replaceStops(stops.stops(), stops.verified());
            return line;
        });
    }

    @Transactional
    public RailwayLine changeStatus(String code, LineStatus newStatus, String reason) {
        RailwayLine line = get(code);
        LineStatus old = line.changeStatus(newStatus);
        if (old != newStatus) {
            events.publishEvent(new LineStatusChanged(line.getCode(), line.getName(), old, newStatus, reason));
        }
        return line;
    }

    @Transactional
    public void delete(String code) {
        repository.delete(get(code));
    }

    private ValidatedStops validateStops(List<LineDefinition.Stop> requested) {
        validateStopsShape(requested);
        StationVerification check = stations.verify(requested.stream().map(LineDefinition.Stop::stationCode).toList());
        if (check.hasProblems()) {
            throw new InvalidReferenceException("Unknown or inactive stations: " + check.missingOrInactive());
        }
        List<LineStop> stops = new ArrayList<>();
        for (int i = 0; i < requested.size(); i++) {
            LineDefinition.Stop s = requested.get(i);
            stops.add(new LineStop(i + 1, s.stationCode(), s.distanceKm()));
        }
        return new ValidatedStops(stops, check.verified());
    }

    private record ValidatedStops(List<LineStop> stops, boolean verified) {
    }

    private static void validateStopsShape(List<LineDefinition.Stop> stops) {
        if (new HashSet<>(stops.stream().map(LineDefinition.Stop::stationCode).toList()).size() != stops.size()) {
            throw new InvalidRequestException("A station may appear only once on a line");
        }
        if (stops.getFirst().distanceKm() != 0) {
            throw new InvalidRequestException("First stop must be at distance 0 km");
        }
        for (int i = 1; i < stops.size(); i++) {
            if (stops.get(i).distanceKm() <= stops.get(i - 1).distanceKm()) {
                throw new InvalidRequestException("Stop distances must be strictly increasing");
            }
        }
    }
}
