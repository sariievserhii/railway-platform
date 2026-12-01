package com.railway.dispatch.domain;

/** What happened to a trip. dispatch-service's own vocabulary, translated to the published contract at the edge. */
public enum TripChange {
    SCHEDULED,
    DEPARTED,
    POSITION_UPDATED,
    DELAYED,
    ARRIVED,
    CANCELLED
}
