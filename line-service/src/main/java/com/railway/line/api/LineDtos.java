package com.railway.line.api;

import java.util.List;

import com.railway.line.domain.LineStatus;
import com.railway.line.domain.LineStop;
import com.railway.line.domain.RailwayLine;
import com.railway.line.service.LineDefinition;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class LineDtos {

    private LineDtos() {
    }

    public record StopRequest(@NotBlank String stationCode, @NotNull @Min(0) Integer distanceKm) {
    }

    public record LineRequest(
            @NotBlank @Pattern(regexp = "[A-Z0-9-]{1,16}") String code,
            @NotBlank String name,
            @NotNull @Min(20) @Max(400) Integer maxSpeedKmh,
            /* optional, defaults to false */
            Boolean electrified,
            @NotNull @Size(min = 2, message = "a line needs at least 2 stops") List<@Valid StopRequest> stops) {

        public boolean isElectrified() {
            return Boolean.TRUE.equals(electrified);
        }

        /** Web -> business: the dependency points from the API layer to the service layer, never back. */
        public LineDefinition toDefinition() {
            return new LineDefinition(code, name, maxSpeedKmh, isElectrified(), stops.stream()
                    .map(s -> new LineDefinition.Stop(s.stationCode(), s.distanceKm()))
                    .toList());
        }
    }

    public record StatusChangeRequest(@NotNull LineStatus status, String reason) {
    }

    public record StopResponse(int order, String stationCode, int distanceKm) {
        static StopResponse from(LineStop s) {
            return new StopResponse(s.getStopOrder(), s.getStationCode(), s.getDistanceKm());
        }
    }

    public record LineResponse(
            Long id, String code, String name, int maxSpeedKmh, boolean electrified, LineStatus status,
            boolean stationsVerified, int lengthKm, List<StopResponse> stops) {

        public static LineResponse from(RailwayLine l) {
            return new LineResponse(l.getId(), l.getCode(), l.getName(), l.getMaxSpeedKmh(), l.isElectrified(),
                    l.getStatus(), l.isStationsVerified(), l.lengthKm(),
                    l.getStops().stream().map(StopResponse::from).toList());
        }
    }
}
