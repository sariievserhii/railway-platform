package com.railway.line.service.port;

import java.util.Set;

/**
 * Outcome of checking station codes.
 *
 * @param verified          false when station-service could not be asked (graceful degradation)
 * @param missingOrInactive codes that don't exist or are inactive; always empty when not verified
 */
public record StationVerification(boolean verified, Set<String> missingOrInactive) {

    public StationVerification {
        missingOrInactive = Set.copyOf(missingOrInactive);
    }

    public static StationVerification verified(Set<String> missingOrInactive) {
        return new StationVerification(true, missingOrInactive);
    }

    public static StationVerification unavailable() {
        return new StationVerification(false, Set.of());
    }

    /** True only when the check actually ran and found a problem. */
    public boolean hasProblems() {
        return verified && !missingOrInactive.isEmpty();
    }
}
