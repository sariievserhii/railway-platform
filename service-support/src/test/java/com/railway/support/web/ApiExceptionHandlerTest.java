package com.railway.support.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.railway.support.error.AlreadyExistsException;
import com.railway.support.error.BusinessRuleViolationException;
import com.railway.support.error.DependencyUnavailableException;
import com.railway.support.error.InvalidReferenceException;
import com.railway.support.error.InvalidRequestException;
import com.railway.support.error.NotFoundException;
import com.railway.support.error.StaleVersionException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Pins the business-meaning -> HTTP contract so a refactor can't silently change status codes. */
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void mapsEveryBusinessExceptionToItsStatus() {
        assertThat(handler.domain(NotFoundException.of("Train", "IC-1")).getStatus()).isEqualTo(404);
        assertThat(handler.domain(AlreadyExistsException.of("Line", "L1")).getStatus()).isEqualTo(409);
        assertThat(handler.domain(new BusinessRuleViolationException("x")).getStatus()).isEqualTo(409);
        assertThat(handler.domain(new InvalidRequestException("x")).getStatus()).isEqualTo(400);
        assertThat(handler.domain(new InvalidReferenceException("x")).getStatus()).isEqualTo(422);
        assertThat(handler.domain(new DependencyUnavailableException("x")).getStatus()).isEqualTo(503);
        assertThat(handler.domain(new StaleVersionException("x")).getStatus()).isEqualTo(412);
    }

    @Test
    void keepsTheBusinessMessageAsDetail() {
        var problem = handler.domain(NotFoundException.of("Trip", 42));
        assertThat(problem.getDetail()).isEqualTo("Trip 42 not found");
        assertThat(problem.getTitle()).isEqualTo(HttpStatus.NOT_FOUND.getReasonPhrase());
    }
}
