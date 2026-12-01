package com.railway.station.api;

import java.util.List;
import java.util.Optional;

import com.railway.station.api.StationDtos.StationRequest;
import com.railway.station.api.StationDtos.StationResponse;
import com.railway.station.domain.Station;
import com.railway.station.domain.StationDetails;
import com.railway.station.service.StationService;
import com.railway.support.error.StaleVersionException;

import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP mapping only: request/response shapes and the ETag <-> version translation.
 * Rules and transactions live in {@link StationService}.
 */
@RestController
@RequestMapping("/api/stations")
@RequiredArgsConstructor
public class StationController {

    private final StationService service;

    @GetMapping
    public List<StationResponse> list(@RequestParam(required = false) String city) {
        return service.list(city).stream().map(StationResponse::from).toList();
    }

    /** Bulk lookup used by line-service to validate the stops of a line. */
    @GetMapping("/batch")
    public List<StationResponse> batch(@RequestParam List<String> codes) {
        return service.findByCodes(codes).stream().map(StationResponse::from).toList();
    }

    /** Returns an ETag carrying the entity version; send it back in If-Match when updating. */
    @GetMapping("/{code}")
    public ResponseEntity<StationResponse> get(@PathVariable String code) {
        return withEtag(service.get(code));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StationResponse create(@Valid @RequestBody StationRequest request) {
        return StationResponse.from(service.create(request.code(), detailsOf(request)));
    }

    /** {@code If-Match} with a stale ETag -> 412 (via StaleVersionException); omitted -> unconditional update. */
    @PutMapping("/{code}")
    public ResponseEntity<StationResponse> update(@PathVariable String code,
                                                  @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                                  @Valid @RequestBody StationRequest request) {
        return withEtag(service.update(code, expectedVersion(code, ifMatch), detailsOf(request)));
    }

    @PatchMapping("/{code}/active")
    public StationResponse setActive(@PathVariable String code, @RequestParam boolean value) {
        return StationResponse.from(service.setActive(code, value));
    }

    @DeleteMapping("/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String code) {
        service.delete(code);
    }

    private static StationDetails detailsOf(StationRequest r) {
        return new StationDetails(r.name(), r.city(), r.platforms(), r.latitude(), r.longitude());
    }

    private static ResponseEntity<StationResponse> withEtag(Station station) {
        return ResponseEntity.ok().eTag("\"" + station.getVersion() + "\"").body(StationResponse.from(station));
    }

    /**
     * {@code "3"} -> 3; absent or {@code *} (= "any current version") -> no condition.
     * Anything else can never match: If-Match uses strong comparison (RFC 9110), so weak tags like
     * {@code W/"3"} and malformed values fail the precondition.
     */
    private static Optional<Long> expectedVersion(String code, String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank() || ifMatch.trim().equals("*")) {
            return Optional.empty();
        }
        String tag = ifMatch.trim();
        try {
            if (tag.length() < 3 || !tag.startsWith("\"") || !tag.endsWith("\"")) {
                throw new NumberFormatException(tag);
            }
            return Optional.of(Long.parseLong(tag.substring(1, tag.length() - 1)));
        } catch (NumberFormatException e) {
            throw new StaleVersionException("Station " + code + ": If-Match " + ifMatch + " does not match any version");
        }
    }
}
