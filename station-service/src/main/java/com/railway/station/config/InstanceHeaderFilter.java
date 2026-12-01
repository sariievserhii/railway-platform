package com.railway.station.config;

import org.jspecify.annotations.NullMarked;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Adds an {@code X-Served-By} header naming this instance, so you can watch the gateway's
 * load balancer spread requests across station-service replicas.
 */
@Component
@NullMarked
public class InstanceHeaderFilter extends OncePerRequestFilter {

    private final String instanceId;

    public InstanceHeaderFilter(@Value("${eureka.instance.instance-id:station-service}") String instanceId) {
        this.instanceId = instanceId;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // our own diagnostic header, not a standard one
        //noinspection UastIncorrectHttpHeaderInspection
        response.setHeader("X-Served-By", instanceId);
        chain.doFilter(request, response);
    }
}
