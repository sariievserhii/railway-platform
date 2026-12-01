package com.railway.gateway.security;

import org.jspecify.annotations.NullMarked;

import java.net.InetSocketAddress;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Security audit trail at the edge: one structured event (logger {@code AUDIT}, exported via OTLP to
 * Elasticsearch, searchable by {@code audit.event}) per rejected request:
 * <ul>
 *   <li>{@code authentication-failed}: missing, forged, expired or foreign token (401)</li>
 *   <li>{@code access-denied}: valid token, insufficient role (403)</li>
 *   <li>{@code rate-limited} / {@code concurrency-limited}: per-user limits hit (429)</li>
 * </ul>
 * Successful changes are audited by the service that performs them. Runs <b>before</b> the Spring Security
 * filter chain so it also sees what the chain rejects; {@link PrincipalCapture} (inside the chain) tells it who
 * the caller was. The client IP comes from {@code X-Forwarded-For}, which only the nginx edge can set: the
 * gateway port is not published.
 */
@Component
@NullMarked
public class GatewayAuditFilter implements WebFilter, Ordered {

    static final String PRINCIPAL_ATTRIBUTE = GatewayAuditFilter.class.getName() + ".principal";
    static final String REJECTION_ATTRIBUTE = GatewayAuditFilter.class.getName() + ".rejection";
    private static final Logger AUDIT = LoggerFactory.getLogger("AUDIT");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        // just before the status line is sent: the event is on record before the client sees the response
        exchange.getResponse().beforeCommit(() -> Mono.fromRunnable(() -> record(exchange)));
        return chain.filter(exchange);
    }

    private static void record(ServerWebExchange exchange) {
        HttpStatusCode status = exchange.getResponse().getStatusCode();
        if (status == null) {
            return;
        }
        String event = switch (status.value()) {
            case 401 -> "authentication-failed";
            case 403 -> "access-denied";
            case 429 -> exchange.getAttributeOrDefault(REJECTION_ATTRIBUTE, "rate-limited");
            default -> null;
        };
        if (event == null) {
            return;
        }
        ServerHttpRequest request = exchange.getRequest();
        String user = exchange.getAttributeOrDefault(PRINCIPAL_ATTRIBUTE, "anonymous");
        String clientIp = clientIp(request);
        AUDIT.atWarn()
                .addKeyValue("audit.event", event)
                .addKeyValue("audit.user", user)
                .addKeyValue("audit.method", request.getMethod().name())
                .addKeyValue("audit.path", request.getPath().value())
                .addKeyValue("audit.status", status.value())
                .addKeyValue("audit.client_ip", clientIp)
                .log("{} user={} {} {} -> {} from {}", event, user, request.getMethod(), request.getPath(),
                        status.value(), clientIp);
    }

    private static String clientIp(ServerHttpRequest request) {
        String forwarded = request.getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        InetSocketAddress remote = request.getRemoteAddress();
        return remote == null ? "unknown" : remote.getAddress().getHostAddress();
    }

    @Override
    public int getOrder() {
        return -101; // just outside Spring Security's WebFilterChainProxy (-100)
    }

    /**
     * Inside the security chain, after token authentication: remembers who the caller is in an exchange
     * attribute (attributes are shared by every decorated copy of the exchange, unlike the security context).
     */
    public static class PrincipalCapture implements WebFilter {

        @Override
        public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
            return ReactiveSecurityContextHolder.getContext()
                    .mapNotNull(SecurityContext::getAuthentication)
                    .filter(Authentication::isAuthenticated)
                    .doOnNext(auth -> exchange.getAttributes().put(PRINCIPAL_ATTRIBUTE, auth.getName()))
                    .then(chain.filter(exchange));
        }
    }
}
