package com.railway.dispatch.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import com.railway.dispatch.service.port.LineDirectory;
import com.railway.dispatch.service.port.LineInfo;
import com.railway.support.error.DependencyUnavailableException;
import com.railway.test.containers.KafkaContainers;
import com.railway.test.containers.PostgresContainers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;

/**
 * The real HTTP adapter (load balancer, circuit breaker, HTTP client from service-support) against a fake
 * line-service that answers slowly. Pins down how long dispatch waits for line-service: the circuit breaker runs
 * on the caller's thread without a time limiter, so the bound is the HTTP client's read timeout
 * ({@code railway.http-client.read-timeout}, 3 s). A slow but healthy answer is accepted; a hung line-service makes
 * the request fail after ~3 s with a clear "unavailable" error instead of blocking the dispatcher.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({PostgresContainers.class, KafkaContainers.class})
class LineServiceClientTimeoutIT {

    /** line code -> how long the fake line-service takes to answer */
    private static final Map<String, Duration> DELAYS = Map.of(
            "SLOW", Duration.ofMillis(1500),  // slow, but within the 3 s read timeout
            "HUNG", Duration.ofSeconds(8));   // a dependency that does not answer in time

    private static final HttpServer LINE_SERVICE = startFakeLineService();

    @DynamicPropertySource
    static void lineServiceInstance(DynamicPropertyRegistry registry) {
        // Eureka is off in tests: Spring Cloud's simple discovery client resolves lb://line-service to the fake
        registry.add("spring.cloud.discovery.client.simple.instances.line-service[0].uri",
                () -> "http://localhost:" + LINE_SERVICE.getAddress().getPort());
    }

    @AfterAll
    static void stopFakeLineService() {
        LINE_SERVICE.stop(0);
    }

    @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#decoder")
    JwtDecoder jwtDecoder;

    @Autowired LineDirectory lines;

    @Test
    void slowButHealthyLineServiceIsWaitedFor() {
        assertThat(lines.findLine("SLOW")).get().extracting(LineInfo::stationCodes)
                .asInstanceOf(LIST).containsExactly("A", "B");
    }

    @Test
    void hungLineServiceIsCutOffByTheReadTimeout() {
        long start = System.nanoTime();
        assertThatThrownBy(() -> lines.findLine("HUNG")).isInstanceOf(DependencyUnavailableException.class);
        Duration waited = Duration.ofNanos(System.nanoTime() - start);
        assertThat(waited).isGreaterThanOrEqualTo(Duration.ofMillis(2900)).isLessThan(Duration.ofSeconds(6));
    }

    private static HttpServer startFakeLineService() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/api/lines/", LineServiceClientTimeoutIT::answer);
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void answer(HttpExchange exchange) throws IOException {
        String code = exchange.getRequestURI().getPath().substring("/api/lines/".length());
        try {
            Thread.sleep(DELAYS.getOrDefault(code, Duration.ZERO));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        byte[] body = """
                {"code":"%s","status":"OPEN","stops":[{"order":1,"stationCode":"A"},{"order":2,"stationCode":"B"}]}"""
                .formatted(code).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        try {
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        } catch (IOException clientGone) {
            // the caller gave up (time limit): nothing to answer
        } finally {
            exchange.close();
        }
    }
}
