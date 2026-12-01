package com.railway.support.error;

/**
 * The input refers to something owned by another service that does not exist or is not usable
 * (e.g. scheduling a trip on a line that line-service doesn't know).
 */
public final class InvalidReferenceException extends DomainException {

    public InvalidReferenceException(String message) {
        super(message);
    }
}
