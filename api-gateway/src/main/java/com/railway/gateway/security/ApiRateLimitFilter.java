package com.railway.gateway.security;

import org.jspecify.annotations.NullMarked;

import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Per-user limits for all routed API traffic, keyed by the authenticated user, so one account (leaked token,
 * buggy client, attacker) can neither flood the backend nor starve other users:
 * <ul>
 *   <li><b>rate</b>: at most N requests per second (fixed 1-second window)</li>
 *   <li><b>concurrency</b>: at most M requests in flight at once, so one user's burst can't fill the shared
 *       downstream capacity</li>
 * </ul>
 * Both answer 429 with Retry-After. The counters live in <b>Redis</b>, shared by every gateway replica: adding
 * replicas does not multiply a user's budget. Each check is one atomic Lua script (no read-modify-write races
 * between replicas). Per-IP limits for anonymous traffic are enforced earlier, at the nginx edge.
 * <p>
 * If Redis is unreachable the filter <b>fails open</b> (logs and lets the request through): an outage of the
 * limiter must not become an outage of the API, and the edge's per-IP limits still apply.
 */
@Component
@Slf4j
@NullMarked
public class ApiRateLimitFilter implements GlobalFilter, Ordered {

    static final long ALLOWED = 0;
    static final long RATE_EXCEEDED = 1;
    static final long TOO_MANY_IN_FLIGHT = 2;

    /**
     * KEYS: rate window, in-flight counter. ARGV: rate limit, concurrency limit, in-flight TTL (seconds).
     * The in-flight TTL is a safety net: if a gateway crashes mid-request its slots are never released, so
     * the counter expires once the user has been idle for that long instead of locking them out forever.
     */
    private static final RedisScript<Long> ACQUIRE = RedisScript.of("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('EXPIRE', KEYS[1], 2) end
            if n > tonumber(ARGV[1]) then return 1 end
            local c = redis.call('INCR', KEYS[2])
            redis.call('EXPIRE', KEYS[2], ARGV[3])
            if c > tonumber(ARGV[2]) then
              redis.call('DECR', KEYS[2])
              return 2
            end
            return 0
            """, Long.class);

    private static final RedisScript<Long> RELEASE = RedisScript.of("""
            local c = redis.call('DECR', KEYS[1])
            if c <= 0 then redis.call('DEL', KEYS[1]) end
            return c
            """, Long.class);

    private final ReactiveStringRedisTemplate redis;
    private final List<String> limits;

    public ApiRateLimitFilter(ReactiveStringRedisTemplate redis,
                              @Value("${railway.gateway.rate-limit.requests-per-second:200}") int limitPerSecond,
                              @Value("${railway.gateway.rate-limit.max-concurrent-requests:50}") int maxConcurrent,
                              @Value("${railway.gateway.rate-limit.in-flight-ttl:60s}") Duration inFlightTtl) {
        this.redis = redis;
        this.limits = List.of(String.valueOf(limitPerSecond), String.valueOf(maxConcurrent),
                String.valueOf(inFlightTtl.toSeconds()));
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return exchange.getPrincipal()
                .map(Principal::getName)
                .defaultIfEmpty("anonymous")
                .flatMap(user -> acquire(user).flatMap(verdict -> {
                    if (verdict == ALLOWED) {
                        // the slot is released however the request ends: completed, failed or cancelled by the client
                        return chain.filter(exchange).doFinally(signal -> release(user));
                    }
                    if (verdict == RATE_EXCEEDED || verdict == TOO_MANY_IN_FLIGHT) {
                        exchange.getAttributes().put(GatewayAuditFilter.REJECTION_ATTRIBUTE,
                                verdict == RATE_EXCEEDED ? "rate-limited" : "concurrency-limited");
                        return tooManyRequests(exchange);
                    }
                    return chain.filter(exchange); // Redis unavailable: fail open, nothing was acquired
                }));
    }

    private Mono<Long> acquire(String user) {
        long window = Instant.now().getEpochSecond();
        return redis.execute(ACQUIRE, List.of(rateKey(user, window), inFlightKey(user)), limits)
                .next()
                .onErrorResume(e -> {
                    log.warn("Rate limiter unavailable, allowing request for {}: {}", user, e.toString());
                    return Mono.just(-1L);
                });
    }

    private void release(String user) {
        redis.execute(RELEASE, List.of(inFlightKey(user)))
                .next()
                .subscribe(null, e -> log.warn("Could not release in-flight slot of {}: {}", user, e.toString()));
    }

    /** Current in-flight count for a user (for tests and diagnostics). */
    public Mono<Long> inFlight(String user) {
        return redis.opsForValue().get(inFlightKey(user)).map(Long::parseLong).defaultIfEmpty(0L);
    }

    // {user} is a hash tag: both keys of one user land in the same Redis Cluster slot, as Lua scripts require
    private static String rateKey(String user, long epochSecond) {
        return "rl:{" + user + "}:rate:" + epochSecond;
    }

    private static String inFlightKey(String user) {
        return "rl:{" + user + "}:inflight";
    }

    private static Mono<Void> tooManyRequests(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        exchange.getResponse().getHeaders().set(HttpHeaders.RETRY_AFTER, "1");
        return exchange.getResponse().setComplete();
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 100; // before routing / load balancing
    }
}
