package com.railway.dispatch.api;

import java.time.Instant;
import java.util.List;

import com.railway.dispatch.domain.Train;
import com.railway.dispatch.domain.Trip;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public final class DispatchDtos {

    private DispatchDtos() {
    }

    public record TrainRequest(
            @NotBlank @Pattern(regexp = "[A-Z0-9-]{1,16}") String number,
            @NotNull Train.Type type,
            @NotNull @Min(0) @Max(2000) Integer capacity) {
    }

    public record TrainResponse(Long id, String number, Train.Type type, int capacity, Train.Status status) {
        public static TrainResponse from(Train t) {
            return new TrainResponse(t.getId(), t.getNumber(), t.getType(), t.getCapacity(), t.getStatus());
        }
    }

    public record ScheduleTripRequest(
            @NotBlank String trainNumber,
            @NotBlank String lineCode,
            @NotNull Instant scheduledDeparture,
            /* optional: run the line in the opposite direction */
            Boolean reverse) {

        public boolean isReverse() {
            return Boolean.TRUE.equals(reverse);
        }
    }

    public record PositionRequest(@NotBlank String stationCode) {
    }

    public record DelayRequest(@NotNull @Min(1) @Max(1440) Integer minutes, String reason) {
    }

    public record CancelRequest(String reason) {
    }

    public record TripResponse(
            Long id, String trainNumber, String lineCode, String origin, String destination, List<String> route,
            Instant scheduledDeparture, Instant actualDeparture, Instant actualArrival,
            String currentStation, int delayMinutes, Trip.Status status, String cancelReason) {

        public static TripResponse from(Trip t) {
            return new TripResponse(t.getId(), t.getTrain().getNumber(), t.getLineCode(), t.origin(), t.destination(),
                    List.copyOf(t.getRoute()), t.getScheduledDeparture(), t.getActualDeparture(), t.getActualArrival(),
                    t.getCurrentStationCode(), t.getDelayMinutes(), t.getStatus(), t.getCancelReason());
        }
    }
}
