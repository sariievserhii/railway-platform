package com.railway.gateway;

import java.time.Instant;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;

/**
 * Target of the gateway CircuitBreaker filters' {@code fallbackUri}. Invoked when a downstream
 * service is down, too slow, or its circuit is open. Logs the cause, which would otherwise be swallowed.
 */
@RestController
@RequestMapping("/fallback")
@Slf4j
public class FallbackController {

    // every method a routed request can have: the circuit breaker forwards the original request here
    @RequestMapping(value = "/{service}", method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT,
            RequestMethod.PATCH, RequestMethod.DELETE})
    public ResponseEntity<Map<String, Object>> fallback(@PathVariable String service, ServerWebExchange exchange) {
        Throwable cause = exchange.getAttribute(ServerWebExchangeUtils.CIRCUITBREAKER_EXECUTION_EXCEPTION_ATTR);
        log.warn("Fallback for {} ({} {}): {}", service, exchange.getRequest().getMethod(),
                exchange.getRequest().getPath(), cause == null ? "unknown" : cause.toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "status", HttpStatus.SERVICE_UNAVAILABLE.value(),
                "service", service,
                "message", service + " is temporarily unavailable. Please retry shortly.",
                "timestamp", Instant.now().toString()));
    }
}
