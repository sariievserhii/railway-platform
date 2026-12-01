package com.railway.support.error;

/** The input itself is invalid, independent of any stored state (e.g. stop distances not increasing). */
public final class InvalidRequestException extends DomainException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
