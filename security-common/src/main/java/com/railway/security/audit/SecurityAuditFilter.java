package com.railway.security.audit;

import org.jspecify.annotations.NullMarked;

import java.io.IOException;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Security audit trail for a servlet service: one structured event (logger {@code AUDIT}) per security-relevant
 * request, exported with the other logs (OTLP -> Elasticsearch), searchable by {@code audit.event}.
 * <ul>
 *   <li>{@code authentication-failed}: missing, forged or expired token (401)</li>
 *   <li>{@code access-denied}: valid token, insufficient role (403)</li>
 *   <li>{@code change}: a successful state-changing request (POST/PUT/PATCH/DELETE): who changed what</li>
 * </ul>
 * Runs <b>outside</b> the Spring Security chain, so it also sees requests the chain rejects;
 * {@link PrincipalCapture} (inside the chain) tells it who the caller was.
 */
@NullMarked
public class SecurityAuditFilter extends OncePerRequestFilter {

    static final String PRINCIPAL_ATTRIBUTE = SecurityAuditFilter.class.getName() + ".principal";
    private static final Set<String> WRITES = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final Logger AUDIT = LoggerFactory.getLogger("AUDIT");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } finally {
            record(request, response.getStatus());
        }
    }

    private static void record(HttpServletRequest request, int status) {
        String event;
        if (status == 401) {
            event = "authentication-failed";
        } else if (status == 403) {
            event = "access-denied";
        } else if (status < 400 && WRITES.contains(request.getMethod())) {
            event = "change";
        } else {
            return;
        }
        Object principal = request.getAttribute(PRINCIPAL_ATTRIBUTE);
        String user = principal == null ? "anonymous" : principal.toString();
        (status >= 400 ? AUDIT.atWarn() : AUDIT.atInfo())
                .addKeyValue("audit.event", event)
                .addKeyValue("audit.user", user)
                .addKeyValue("audit.method", request.getMethod())
                .addKeyValue("audit.path", request.getRequestURI())
                .addKeyValue("audit.status", status)
                .addKeyValue("audit.client_ip", request.getRemoteAddr())
                .log("{} user={} {} {} -> {} from {}", event, user, request.getMethod(), request.getRequestURI(), status,
                        request.getRemoteAddr());
    }

    /** Inside the security chain, right after token authentication: remembers who the caller is. */
    public static class PrincipalCapture extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated()) {
                request.setAttribute(PRINCIPAL_ATTRIBUTE, auth.getName());
            }
            chain.doFilter(request, response);
        }
    }
}
