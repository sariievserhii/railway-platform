package com.railway.common.event;

/** Kafka topic names shared by producers and consumers. */
public final class Topics {

    public static final String TRIP_EVENTS = "railway.trip-events";
    public static final String LINE_EVENTS = "railway.line-events";

    private Topics() {
    }
}
