package com.railway.support.error;

/** A resource with the same natural key (code, number, ...) already exists. */
public final class AlreadyExistsException extends DomainException {

    public AlreadyExistsException(String message) {
        super(message);
    }

    /** e.g. {@code AlreadyExistsException.of("Line", "L1")} -> "Line L1 already exists" */
    public static AlreadyExistsException of(String resource, Object id) {
        return new AlreadyExistsException(resource + " " + id + " already exists");
    }
}
