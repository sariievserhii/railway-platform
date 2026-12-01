package com.railway.dispatch.client;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.railway.common.event.LineStatus;
import com.railway.dispatch.service.port.LineDirectory;
import com.railway.dispatch.service.port.LineInfo;
import com.railway.support.error.DependencyUnavailableException;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * HTTP adapter for {@link LineDirectory}: load-balanced (Eureka), circuit-breaker protected call to line-service.
 * A 404 is a normal answer ("no such line") and does not count as a failure; timeouts / 5xx / connection errors
 * trip the breaker, and the fallback reports the dependency as unavailable, because a trip must never be
 * scheduled on a line nobody could check. The JSON shape of line-service stays private to this class.
 */
@Component
@Slf4j
public class LineServiceClient implements LineDirectory {

    private final RestClient restClient;
    private final CircuitBreaker circuitBreaker;

    public LineServiceClient(@LoadBalanced RestClient.Builder builder, CircuitBreakerFactory<?, ?> factory) {
        this.restClient = builder.baseUrl("http://line-service").build();
        this.circuitBreaker = factory.create("line-service");
    }

    @Override
    public Optional<LineInfo> findLine(String code) {
        return circuitBreaker.run(() -> {
            try {
                return Optional.ofNullable(restClient.get().uri("/api/lines/{code}", code).retrieve().body(LineJson.class))
                        .map(LineJson::toLineInfo);
            } catch (HttpClientErrorException.NotFound e) {
                return Optional.empty();
            }
        }, throwable -> {
            log.warn("line-service unavailable: {}", String.valueOf(throwable));
            throw new DependencyUnavailableException(
                    "line-service is unavailable, cannot verify line " + code + ". Try again later.", throwable);
        });
    }

    /** line-service's response body (only the fields we read). */
    record LineJson(String code, LineStatus status, List<StopJson> stops) {
        LineInfo toLineInfo() {
            // a line without stops may come back as null rather than []
            return new LineInfo(code, LineContract.toState(status), (stops == null ? List.<StopJson>of() : stops).stream()
                    .sorted(Comparator.comparingInt(StopJson::order))
                    .map(StopJson::stationCode)
                    .toList());
        }
    }

    record StopJson(int order, String stationCode) {
    }
}
