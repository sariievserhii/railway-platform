package com.railway.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.railway.security.test.ForgedTokens;
import com.railway.security.test.TestJwt;
import com.railway.test.containers.RedisContainers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.reactive.server.WebTestClient;

/** Each test replays an attack that worked (or could have worked) before the hardening. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ActiveProfiles("test")
@Import(RedisContainers.class)
@ExtendWith(OutputCaptureExtension.class)
class GatewaySecurityIT {

    /** stands in for Keycloak's JWKS: only tokens signed by the test realm key are valid */
    @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#reactiveDecoder")
    ReactiveJwtDecoder jwtDecoder;

    @Autowired WebTestClient web;

    @Test
    void anonymousRequestsAreRejected() {
        web.get().uri("/api/stations").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void theOldLoginEndpointsAreGone() {
        // identity moved to Keycloak: the gateway no longer accepts passwords or mints tokens
        web.post().uri("/auth/token").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isUnauthorized();
        web.get().uri("/.well-known/jwks.json").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void tokenForgedWithTheOldCommittedSecretIsRejected() {
        web.get().uri("/actuator/circuitbreakers").header(HttpHeaders.AUTHORIZATION, ForgedTokens.hs256WithOldSecret())
                .exchange().expectStatus().isUnauthorized();
    }

    @Test
    void unsignedTokenIsRejected() {
        web.get().uri("/actuator/circuitbreakers").header(HttpHeaders.AUTHORIZATION, ForgedTokens.algNone())
                .exchange().expectStatus().isUnauthorized();
    }

    @Test
    void tokenSignedByAnyOtherKeyIsRejected() {
        web.get().uri("/actuator/circuitbreakers")
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearerSignedByForeignKey("mallory", "ADMIN"))
                .exchange().expectStatus().isUnauthorized();
    }

    @Test
    void genuineTokenIssuedForAnotherApplicationIsRejected() {
        web.get().uri("/actuator/circuitbreakers")
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearerForAnotherAudience("admin", "ADMIN"))
                .exchange().expectStatus().isUnauthorized();
    }

    @Test
    void realTokensWorkAndRolesAreEnforced() {
        web.get().uri("/actuator/circuitbreakers").header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("admin", "ADMIN"))
                .exchange().expectStatus().isOk();
        web.get().uri("/actuator/circuitbreakers").header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("viewer", "VIEWER"))
                .exchange().expectStatus().isForbidden();
    }

    @Test
    void rejectionsAreAuditedWithUserAndClientIp(CapturedOutput output) {
        web.get().uri("/actuator/circuitbreakers").header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("viewer", "VIEWER"))
                .header("X-Forwarded-For", "203.0.113.7")
                .exchange().expectStatus().isForbidden();
        web.get().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, ForgedTokens.algNone())
                .exchange().expectStatus().isUnauthorized();

        assertThat(output.getOut())
                .contains("access-denied user=viewer GET /actuator/circuitbreakers -> 403 from 203.0.113.7")
                .contains("authentication-failed user=anonymous GET /api/stations -> 401");
    }

    @Test
    void fallbackEndpointsAreNotDirectlyReachable() {
        web.get().uri("/fallback/station-service").header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("admin", "ADMIN"))
                .exchange().expectStatus().isForbidden();
    }

    @Test
    void circuitBreakerFallbackStillWorksInternally() {
        // no backend in this test -> load balancer finds no instance -> circuit breaker forwards to /fallback
        web.get().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("viewer", "VIEWER"))
                .exchange().expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectBody().jsonPath("$.service").isEqualTo("station-service");
    }

    @Test
    void oversizedRequestBodyIsRejected() {
        String huge = "{\"reason\":\"" + "x".repeat(100_000) + "\"}";
        web.post().uri("/api/trips/1/cancel").header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("dispatcher", "DISPATCHER"))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(huge)
                .exchange().expectStatus().isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
    }

    @Test
    void swaggerUiIsPublicAndListsEveryServiceWithKeycloakLogin() {
        web.get().uri("/swagger-ui.html").exchange().expectStatus().is3xxRedirection();
        web.get().uri("/v3/api-docs/swagger-config").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.urls[*].name").value(names -> assertThat(names.toString())
                        .contains("dispatch-service", "line-service", "station-service", "notification-service"))
                .jsonPath("$.oauth2RedirectUrl").isEqualTo("https://localhost/webjars/swagger-ui/oauth2-redirect.html");
        web.get().uri("/webjars/swagger-ui/index.html").exchange().expectStatus().isOk();
    }

    @Test
    void healthDetailsAreHiddenFromAnonymousCallers() {
        web.get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").exists().jsonPath("$.components").doesNotExist();
    }
}
