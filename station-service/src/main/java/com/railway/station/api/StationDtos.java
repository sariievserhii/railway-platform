package com.railway.station.api;

import com.railway.station.domain.Station;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public final class StationDtos {

    private StationDtos() {
    }

    public record StationRequest(
            @NotBlank @Pattern(regexp = "[A-Z0-9-]{2,32}", message = "code must be 2-32 chars of A-Z, 0-9 or '-'")
            String code,
            @NotBlank String name,
            @NotBlank String city,
            @NotNull @Min(1) @Max(50) Integer platforms,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude) {
    }

    public record StationResponse(
            Long id, String code, String name, String city, int platforms,
            Double latitude, Double longitude, boolean active, long version) {

        public static StationResponse from(Station s) {
            return new StationResponse(s.getId(), s.getCode(), s.getName(), s.getCity(), s.getPlatforms(),
                    s.getLatitude(), s.getLongitude(), s.isActive(), s.getVersion());
        }
    }
}
