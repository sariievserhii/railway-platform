package com.railway.line.api;

import java.util.List;

import com.railway.line.domain.LineStatus;
import com.railway.line.api.LineDtos.LineRequest;
import com.railway.line.api.LineDtos.LineResponse;
import com.railway.line.api.LineDtos.StatusChangeRequest;
import com.railway.line.service.LineService;

import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/lines")
@RequiredArgsConstructor
public class LineController {

    private final LineService service;

    @GetMapping
    public List<LineResponse> list(@RequestParam(required = false) LineStatus status,
                                   @RequestParam(required = false) String station) {
        var lines = station != null ? service.findServingStation(station) : service.findAll(status);
        return lines.stream().map(LineResponse::from).toList();
    }

    @GetMapping("/{code}")
    public LineResponse get(@PathVariable String code) {
        return LineResponse.from(service.get(code));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LineResponse create(@Valid @RequestBody LineRequest request) {
        return LineResponse.from(service.create(request.toDefinition()));
    }

    @PutMapping("/{code}")
    public LineResponse update(@PathVariable String code, @Valid @RequestBody LineRequest request) {
        return LineResponse.from(service.update(code, request.toDefinition()));
    }

    /** Opening / closing / putting a line into maintenance publishes a LineStatusEvent to Kafka. */
    @PatchMapping("/{code}/status")
    public LineResponse changeStatus(@PathVariable String code, @Valid @RequestBody StatusChangeRequest request) {
        return LineResponse.from(service.changeStatus(code, request.status(), request.reason()));
    }

    @DeleteMapping("/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String code) {
        service.delete(code);
    }
}
