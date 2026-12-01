package com.railway.line.service;

import java.util.List;

/**
 * Input for creating or redefining a line, in business terms. The web layer maps its request DTO to this,
 * so the service never depends on HTTP request classes.
 */
public record LineDefinition(String code, String name, int maxSpeedKmh, boolean electrified, List<Stop> stops) {

    public LineDefinition {
        stops = List.copyOf(stops);
    }

    /** A stop in travel order, at a distance from the line's start. */
    public record Stop(String stationCode, int distanceKm) {
    }
}
