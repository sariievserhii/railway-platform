package com.railway.station.domain;

/** The editable attributes of a station (everything except its identity, the code). */
public record StationDetails(String name, String city, int platforms, Double latitude, Double longitude) {
}
