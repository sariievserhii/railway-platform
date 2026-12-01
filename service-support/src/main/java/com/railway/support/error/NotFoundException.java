package com.railway.support.error;

/** The requested resource of this service does not exist. */
public final class NotFoundException extends DomainException {

    public NotFoundException(String message) {
        super(message);
    }

    /** e.g. {@code NotFoundException.of("Train", "IC-743")} -> "Train IC-743 not found" */
    public static NotFoundException of(String resource, Object id) {
        return new NotFoundException(resource + " " + id + " not found");
    }
}
