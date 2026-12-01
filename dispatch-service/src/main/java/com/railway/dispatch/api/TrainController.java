package com.railway.dispatch.api;

import java.util.List;

import com.railway.dispatch.api.DispatchDtos.TrainRequest;
import com.railway.dispatch.api.DispatchDtos.TrainResponse;
import com.railway.dispatch.domain.Train;
import com.railway.dispatch.service.TrainService;

import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/trains")
@RequiredArgsConstructor
public class TrainController {

    private final TrainService service;

    @GetMapping
    public List<TrainResponse> list(@RequestParam(required = false) Train.Status status) {
        return service.list(status).stream().map(TrainResponse::from).toList();
    }

    @GetMapping("/{number}")
    public TrainResponse get(@PathVariable String number) {
        return TrainResponse.from(service.get(number));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TrainResponse register(@Valid @RequestBody TrainRequest request) {
        return TrainResponse.from(service.register(request.number(), request.type(), request.capacity()));
    }

    @PatchMapping("/{number}/maintenance")
    public TrainResponse maintenance(@PathVariable String number, @RequestParam boolean value) {
        return TrainResponse.from(service.setMaintenance(number, value));
    }
}
