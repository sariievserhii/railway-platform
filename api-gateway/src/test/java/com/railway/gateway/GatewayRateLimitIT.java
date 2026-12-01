package com.railway.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import com.railway.gateway.security.ApiRateLimitFilter;
import com.railway.security.test.TestJwt;
import com.railway.test.containers.RedisContainers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.reactive.server.WebTestClient;

/** Tiny limits so the throttles are easy to hit; counters live in a real Redis. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "railway.gateway.rate-limit.requests-per-second=3",
        "railway.gateway.rate-limit.max-concurrent-requests=2"})
@AutoConfigureWebTestClient
@ActiveProfiles("test")
@Import(RedisContainers.class)
class GatewayRateLimitIT {

    @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#reactiveDecoder")
    ReactiveJwtDecoder jwtDecoder;

    @Autowired WebTestClient web;
    @Autowired ApiRateLimitFilter limiter;
    @Autowired ReactiveStringRedisTemplate redis;

    private int status(String token) {
        return web.get().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, token)
                .exchange().returnResult(Void.class).getStatus().value();
    }

    @Test
    void apiRequestsBeyondThePerUserRateAreRejected() {
        String token = TestJwt.bearer("viewer", "VIEWER");
        int tooMany = 0;
        for (int i = 0; i < 10; i++) {
            if (status(token) == HttpStatus.TOO_MANY_REQUESTS.value()) {
                tooMany++;
            }
        }
        // 10 requests in well under a second with a limit of 3/s (at most 2 windows -> at most 6 allowed)
        assertThat(tooMany).isGreaterThanOrEqualTo(4);
    }

    @Test
    void theBudgetIsSharedThroughRedisSoAnotherReplicaCannotGrantMore() {
        // simulates another gateway replica that already holds this user's concurrency slots
        redis.opsForValue().set("rl:{greedy}:inflight", "2", Duration.ofSeconds(30)).block();
        assertThat(status(TestJwt.bearer("greedy", "VIEWER"))).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
        // ...while another user is unaffected (no backend -> circuit-breaker fallback 503, but not throttled)
        assertThat(status(TestJwt.bearer("modest", "VIEWER"))).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
    }

    /** The in-flight counter must return to zero however requests end, or a user would slowly lock themselves out. */
    @Test
    void concurrencySlotsAreReleasedAfterEveryRequest() throws InterruptedException {
        String token = TestJwt.bearer("slot-user", "VIEWER");
        for (int i = 0; i < 3; i++) { // includes requests rejected downstream (no backend -> fallback 503)
            status(token);
        }
        long inFlight = -1;
        for (int i = 0; i < 50 && inFlight != 0; i++) { // the release is asynchronous: give it a moment
            inFlight = limiter.inFlight("slot-user").block();
            if (inFlight != 0) {
                Thread.sleep(20);
            }
        }
        assertThat(inFlight).isZero();
    }
}
