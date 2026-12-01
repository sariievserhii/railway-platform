package com.railway.dispatch.config;

import com.railway.support.http.LoadBalancedRestClientConfiguration;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** This service calls other services: opt in to the shared load-balanced, traced, token-propagating RestClient. */
@Configuration(proxyBeanMethods = false)
@Import(LoadBalancedRestClientConfiguration.class)
public class HttpClientConfig {
}