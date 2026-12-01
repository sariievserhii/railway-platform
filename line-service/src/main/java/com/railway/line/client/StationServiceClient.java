package com.railway.line.client;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.railway.line.service.port.StationDirectory;
import com.railway.line.service.port.StationVerification;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * HTTP adapter for {@link StationDirectory}: calls station-service through Eureka + Spring Cloud LoadBalancer
 * ({@code http://station-service}) behind a Resilience4j circuit breaker. If station-service is unavailable the
 * fallback answers "unverified" instead of failing the caller. The JSON shape stays private to this class.
 */
@Component
@Slf4j
public class StationServiceClient implements StationDirectory {

    private final RestClient restClient;
    private final CircuitBreaker circuitBreaker;

    public StationServiceClient(@LoadBalanced RestClient.Builder builder, CircuitBreakerFactory<?, ?> circuitBreakerFactory) {
        this.restClient = builder.baseUrl("http://station-service").build();
        this.circuitBreaker = circuitBreakerFactory.create("station-service");
    }

    @Override
    public StationVerification verify(Collection<String> codes) {
        return circuitBreaker.run(() -> {
            List<StationJson> found = restClient.get()
                    .uri(uri -> uri.path("/api/stations/batch").queryParam("codes", codes.toArray()).build())
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<StationJson>>() { });
            Set<String> activeCodes = found == null ? Set.of() : found.stream()
                    .filter(StationJson::active)
                    .map(StationJson::code)
                    .collect(Collectors.toSet());
            Set<String> missing = codes.stream().filter(c -> !activeCodes.contains(c)).collect(Collectors.toSet());
            return StationVerification.verified(missing);
        }, throwable -> {
            log.warn("station-service unavailable, accepting stops unverified: {}", throwable.toString());
            return StationVerification.unavailable();
        });
    }

    /** station-service's response body (only the fields we read). */
    record StationJson(String code, boolean active) {
    }
}
