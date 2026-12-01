package com.railway.line.service.port;

import java.util.Collection;

/**
 * What line-service needs to know about stations, owned by station-service. Declared in line-service's own terms
 * so {@code LineService} doesn't depend on HTTP or the circuit breaker (Dependency Inversion).
 * Implemented by {@code client.StationServiceClient}.
 */
public interface StationDirectory {

    /**
     * Checks which of the given station codes exist and are active.
     * Never throws for availability problems: if station-service can't answer, the result says "not verified".
     */
    StationVerification verify(Collection<String> codes);
}
