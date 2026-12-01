package com.railway.dispatch.service.port;

import java.util.Optional;

/**
 * What dispatch needs to know about railway lines, owned by line-service. Declared here, in dispatch's own terms,
 * so the business code depends on this abstraction rather than on HTTP, JSON shapes or the circuit breaker
 * (Dependency Inversion). Implemented by {@code client.LineServiceClient}.
 */
public interface LineDirectory {

    /**
     * @return the line, or empty if line-service says it does not exist
     * @throws com.railway.support.error.DependencyUnavailableException if line-service can't answer right now
     */
    Optional<LineInfo> findLine(String code);
}
