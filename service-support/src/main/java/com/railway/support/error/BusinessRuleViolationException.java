package com.railway.support.error;

/**
 * The request is well-formed, but the current state of the domain forbids it
 * (e.g. departing a trip that already arrived, booking a train that is already assigned).
 */
public final class BusinessRuleViolationException extends DomainException {

    public BusinessRuleViolationException(String message) {
        super(message);
    }
}
