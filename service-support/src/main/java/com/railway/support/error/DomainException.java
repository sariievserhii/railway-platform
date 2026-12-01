package com.railway.support.error;

/**
 * Base of all business exceptions. Subclasses say <i>what</i> went wrong in business terms; how that is
 * presented (HTTP status, Kafka retry, ...) is decided at the edges, never by the code that throws.
 * Deliberately free of framework imports so domain entities can throw these.
 */
public abstract sealed class DomainException extends RuntimeException
        permits NotFoundException, AlreadyExistsException, BusinessRuleViolationException,
                InvalidRequestException, InvalidReferenceException, DependencyUnavailableException,
                StaleVersionException {

    protected DomainException(String message) {
        super(message);
    }

    protected DomainException(String message, Throwable cause) {
        super(message, cause);
    }
}
