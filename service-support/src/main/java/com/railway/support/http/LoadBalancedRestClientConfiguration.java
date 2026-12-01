package com.railway.support.http;

import java.net.http.HttpClient;
import java.time.Duration;

import com.railway.security.BearerTokenPropagationInterceptor;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Outgoing HTTP to other services, shared by every service that calls another one. Opt in with
 * {@code @Import(LoadBalancedRestClientConfiguration.class)}; services that make no calls don't get it.
 * <ul>
 *   <li>{@code http://<service-name>} resolved through Eureka, client-side load balanced</li>
 *   <li>traced: each call is a span and carries the {@code traceparent} header</li>
 *   <li>forwards the caller's JWT ({@link BearerTokenPropagationInterceptor})</li>
 *   <li>bounded: slow calls fail fast and count against the circuit breaker</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class LoadBalancedRestClientConfiguration {

    @Bean
    @LoadBalanced
    RestClient.Builder loadBalancedRestClientBuilder(
            ObservationRegistry observationRegistry,
            BearerTokenPropagationInterceptor bearerPropagation,
            @Value("${railway.http-client.connect-timeout:2s}") Duration connectTimeout,
            @Value("${railway.http-client.read-timeout:3s}") Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .requestFactory(requestFactory)
                .observationRegistry(observationRegistry)
                .requestInterceptor(bearerPropagation);
    }
}
