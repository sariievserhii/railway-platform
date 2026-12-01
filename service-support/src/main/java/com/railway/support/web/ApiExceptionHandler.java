package com.railway.support.web;

import com.railway.support.error.AlreadyExistsException;
import com.railway.support.error.BusinessRuleViolationException;
import com.railway.support.error.DependencyUnavailableException;
import com.railway.support.error.DomainException;
import com.railway.support.error.InvalidReferenceException;
import com.railway.support.error.InvalidRequestException;
import com.railway.support.error.NotFoundException;
import com.railway.support.error.StaleVersionException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The only place where business exceptions become HTTP. Shared by every servlet service
 * (registered by {@link ServiceSupportWebAutoConfiguration}), so all services answer errors the same way.
 * <p>
 * Generic JDK exceptions (IllegalStateException, ...) are intentionally <b>not</b> mapped: if a library throws
 * one, that's a bug and must surface as 500, not be disguised as a client error.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(DomainException.class)
    ProblemDetail domain(DomainException e) {
        return ProblemDetail.forStatusAndDetail(statusOf(e), e.getMessage());
    }

    /** Single source of truth for the business-meaning -> HTTP mapping. */
    static HttpStatus statusOf(DomainException e) {
        return switch (e) {
            case NotFoundException ignored -> HttpStatus.NOT_FOUND;
            case AlreadyExistsException ignored -> HttpStatus.CONFLICT;
            case BusinessRuleViolationException ignored -> HttpStatus.CONFLICT;
            case InvalidRequestException ignored -> HttpStatus.BAD_REQUEST;
            case InvalidReferenceException ignored -> HttpStatus.UNPROCESSABLE_CONTENT;
            case DependencyUnavailableException ignored -> HttpStatus.SERVICE_UNAVAILABLE;
            case StaleVersionException ignored -> HttpStatus.PRECONDITION_FAILED;
        };
    }

    /** {@code @Version} mismatch: someone else changed the row between our read and our write. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail optimisticConflict(OptimisticLockingFailureException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The resource was modified concurrently by another request. Reload and retry.");
    }

    /** A row lock could not be acquired in time (another request holds it). */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ProblemDetail lockTimeout(PessimisticLockingFailureException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The resource is locked by another request right now. Retry shortly.");
    }

    /** A database constraint caught what the application didn't (e.g. one active trip per train). */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integrity(DataIntegrityViolationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Request violates a data constraint");
    }
}
