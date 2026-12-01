package com.railway.dispatch.api;

import com.railway.dispatch.api.DispatchDtos.CancelRequest;
import com.railway.dispatch.api.DispatchDtos.DelayRequest;
import com.railway.dispatch.api.DispatchDtos.PositionRequest;
import com.railway.dispatch.api.DispatchDtos.ScheduleTripRequest;
import com.railway.dispatch.api.DispatchDtos.TripResponse;
import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.service.TripOperationsService;
import com.railway.dispatch.service.TripQueryService;
import com.railway.dispatch.service.TripSchedulingService;

import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Dispatcher console: HTTP mapping only; each concern is delegated to its own service. */
@RestController
@RequestMapping("/api/trips")
@RequiredArgsConstructor
public class TripController {

    private final TripQueryService queries;
    private final TripSchedulingService scheduling;
    private final TripOperationsService operations;

    /**
     * Paged: the response size is bounded no matter how many trips exist (size is capped at
     * {@value TripQueryService#MAX_PAGE_SIZE}), so the endpoint can't be used to dump the table or exhaust memory.
     */
    @GetMapping
    public PageResponse<TripResponse> list(@RequestParam(required = false) Trip.Status status,
                                           @RequestParam(required = false) String line,
                                           @RequestParam(required = false) String train,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(queries.list(status, line, train, page, size).map(TripResponse::from));
    }

    @GetMapping("/{id}")
    public TripResponse get(@PathVariable Long id) {
        return TripResponse.from(queries.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TripResponse schedule(@Valid @RequestBody ScheduleTripRequest request) {
        return TripResponse.from(scheduling.schedule(request.trainNumber(), request.lineCode(),
                request.scheduledDeparture(), request.isReverse()));
    }

    @PostMapping("/{id}/depart")
    public TripResponse depart(@PathVariable Long id) {
        return TripResponse.from(operations.depart(id));
    }

    @PostMapping("/{id}/position")
    public TripResponse position(@PathVariable Long id, @Valid @RequestBody PositionRequest request) {
        return TripResponse.from(operations.reportPosition(id, request.stationCode()));
    }

    @PostMapping("/{id}/delay")
    public TripResponse delay(@PathVariable Long id, @Valid @RequestBody DelayRequest request) {
        return TripResponse.from(operations.delay(id, request.minutes(), request.reason()));
    }

    @PostMapping("/{id}/arrive")
    public TripResponse arrive(@PathVariable Long id) {
        return TripResponse.from(operations.arrive(id));
    }

    @PostMapping("/{id}/cancel")
    public TripResponse cancel(@PathVariable Long id, @RequestBody(required = false) CancelRequest request) {
        return TripResponse.from(operations.cancel(id, request == null ? null : request.reason()));
    }
}
