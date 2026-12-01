package com.railway.support.error;

/**
 * The client based its change on an outdated version of the resource (lost-update protection).
 * Over HTTP this is a failed precondition (If-Match did not match the current ETag).
 */
public final class StaleVersionException extends DomainException {

    public StaleVersionException(String message) {
        super(message);
    }
}
