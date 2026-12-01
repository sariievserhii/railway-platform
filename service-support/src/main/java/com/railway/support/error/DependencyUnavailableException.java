package com.railway.support.error;

/** Another service needed to complete the operation is unavailable (circuit open, timeout, ...). Retryable. */
public final class DependencyUnavailableException extends DomainException {

    public DependencyUnavailableException(String message) {
        super(message);
    }

    public DependencyUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
