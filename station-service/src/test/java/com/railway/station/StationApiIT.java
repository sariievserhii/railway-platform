package com.railway.station;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Objects;

import com.railway.security.Roles;
import com.railway.security.test.TestJwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import com.railway.station.domain.Station;
import com.railway.station.domain.StationRepository;

import com.railway.test.containers.PostgresContainers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresContainers.class)
@ExtendWith(OutputCaptureExtension.class)
class StationApiIT {

    @Autowired MockMvcTester mvc;
    @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#decoder")
    JwtDecoder jwtDecoder; // service trusts the test key instead of fetching the gateway's JWKS
    @Autowired StationRepository repository;
    @Autowired PlatformTransactionManager txManager;

    private String bearer(String user, String... roles) {
        return TestJwt.bearer(user, roles);
    }

    private static String body(String code, String name, int platforms) {
        return """
                {"code":"%s","name":"%s","city":"Test","platforms":%d,"latitude":50.0,"longitude":30.0}
                """.formatted(code, name, platforms);
    }

    /** The shared defaults (service-support + observability-common) really reach a running service. */
    @Test
    void sharedConfigurationDefaultsAreApplied(@Autowired org.springframework.core.env.Environment env) {
        assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(env.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
        assertThat(env.getProperty("eureka.instance.lease-expiration-duration-in-seconds")).isEqualTo("15");
        assertThat(env.getProperty("management.observations.enable.spring.security")).isEqualTo("false");
        // ...while the service's own test profile still overrides a default
        assertThat(env.getProperty("management.tracing.export.enabled")).isEqualTo("false");
    }

    /** OSIV is off in behaviour, not just in config, and the fail-fast guard is active in a real service. */
    @Test
    void openSessionInViewIsReallyOff(@Autowired org.springframework.context.ApplicationContext context) {
        assertThat(context.getBeansOfType(
                org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor.class)).isEmpty();
        assertThat(context.getBeansOfType(com.railway.support.jpa.OpenInViewGuard.class)).hasSize(1);
    }

    /** Swagger UI loads the description before anyone signs in; it holds endpoints and shapes, no data. */
    @Test
    void openApiDescriptionIsPublicAndDeclaresTheKeycloakLogin() throws Exception {
        MvcTestResult docs = mvc.get().uri("/v3/api-docs").exchange();
        assertThat(docs).hasStatusOk();
        String json = docs.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(json)
                .contains("\"title\":\"station-service\"")
                .contains("\"/api/stations\"", "\"/api/stations/{code}\"")
                .contains("\"keycloak\"", "\"authorizationCode\"")
                .contains("https://keycloak.test/auth/realms/railway/protocol/openid-connect/auth")
                .contains("\"servers\":[{\"url\":\"/\"");
    }

    @Test
    void requestsWithoutTokenAreRejected() {
        assertThat(mvc.get().uri("/api/stations")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = bearer("viewer", Roles.VIEWER);
        assertThat(mvc.get().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, token + "x"))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    /** Defense in depth: even if a request bypassed the gateway, forged tokens fail at the service too. */
    @Test
    void forgedTokensAreRejectedByTheServiceItself() {
        for (String forged : List.of(com.railway.security.test.ForgedTokens.hs256WithOldSecret(),
                com.railway.security.test.ForgedTokens.algNone(),
                TestJwt.bearerSignedByForeignKey("mallory", Roles.ADMIN))) {
            assertThat(mvc.get().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, forged))
                    .hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }

    @Test
    void viewerCanReadButNotWrite() {
        String viewer = bearer("viewer", Roles.VIEWER);
        assertThat(mvc.get().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, viewer)).hasStatusOk();
        assertThat(mvc.post().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, viewer)
                .contentType(MediaType.APPLICATION_JSON).content(body("V-1", "Nope", 2)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    /** Security audit trail: who was refused, who changed what, from which client address (first X-Forwarded-For). */
    @Test
    void securityEventsAndChangesAreAudited(CapturedOutput output) {
        assertThat(mvc.post().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, bearer("viewer", Roles.VIEWER))
                .header("X-Forwarded-For", "198.51.100.9, 172.18.0.5")
                .contentType(MediaType.APPLICATION_JSON).content(body("AUD-0", "Nope", 2)))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.post().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, bearer("operator", Roles.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(body("AUD-1", "Audited", 2)))
                .hasStatus(HttpStatus.CREATED);
        assertThat(mvc.get().uri("/api/stations")).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(output.getOut())
                .contains("access-denied user=viewer POST /api/stations -> 403 from 198.51.100.9")
                .contains("change user=operator POST /api/stations -> 201")
                .contains("authentication-failed user=anonymous GET /api/stations -> 401");
    }

    @Test
    void etagAndIfMatchPreventLostUpdates() {
        String operator = bearer("operator", Roles.OPERATOR);
        assertThat(mvc.post().uri("/api/stations").header(HttpHeaders.AUTHORIZATION, operator)
                .contentType(MediaType.APPLICATION_JSON).content(body("ETAG-1", "Original", 3)))
                .hasStatus(HttpStatus.CREATED);

        MvcTestResult get = mvc.get().uri("/api/stations/ETAG-1").header(HttpHeaders.AUTHORIZATION, operator).exchange();
        String etag = Objects.requireNonNull(get.getResponse().getHeader(HttpHeaders.ETAG), "ETag header missing");
        assertThat(etag).isEqualTo("\"0\"");

        // first editor wins and receives a new ETag
        MvcTestResult first = mvc.put().uri("/api/stations/ETAG-1").header(HttpHeaders.AUTHORIZATION, operator)
                .header(HttpHeaders.IF_MATCH, etag)
                .contentType(MediaType.APPLICATION_JSON).content(body("ETAG-1", "Edited by A", 4)).exchange();
        assertThat(first).hasStatusOk();
        assertThat(first.getResponse().getHeader(HttpHeaders.ETAG)).isEqualTo("\"1\"");

        // second editor still holds the old ETag -> 412 instead of silently overwriting A's change
        assertThat(mvc.put().uri("/api/stations/ETAG-1").header(HttpHeaders.AUTHORIZATION, operator)
                .header(HttpHeaders.IF_MATCH, etag)
                .contentType(MediaType.APPLICATION_JSON).content(body("ETAG-1", "Edited by B", 5)))
                .hasStatus(HttpStatus.PRECONDITION_FAILED);

        assertThat(repository.findByCode("ETAG-1")).get().extracting(Station::getName).isEqualTo("Edited by A");

        // weak or malformed tags never satisfy If-Match (strong comparison)
        for (String bad : List.of("W/\"1\"", "1", "\"one\"")) {
            assertThat(mvc.put().uri("/api/stations/ETAG-1").header(HttpHeaders.AUTHORIZATION, operator)
                    .header(HttpHeaders.IF_MATCH, bad)
                    .contentType(MediaType.APPLICATION_JSON).content(body("ETAG-1", "Sneaky", 6)))
                    .hasStatus(HttpStatus.PRECONDITION_FAILED);
        }
        // "*" means "whatever the current version is"
        assertThat(mvc.put().uri("/api/stations/ETAG-1").header(HttpHeaders.AUTHORIZATION, operator)
                .header(HttpHeaders.IF_MATCH, "*")
                .contentType(MediaType.APPLICATION_JSON).content(body("ETAG-1", "Edited by C", 7)))
                .hasStatusOk();
    }

    /**
     * Deterministic race: transaction A reads the station, transaction B updates and commits it,
     * then A writes -> @Version check fails and A is rolled back.
     */
    @Test
    void concurrentTransactionsOnSameRowFailOptimistically() {
        repository.save(new Station("OPT-1", "Race", "Test", 2, null, null));
        TransactionTemplate txA = new TransactionTemplate(txManager);
        TransactionTemplate txB = new TransactionTemplate(txManager);
        txB.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> txA.executeWithoutResult(a -> {
            Station seenByA = repository.findByCode("OPT-1").orElseThrow();       // version 0

            txB.executeWithoutResult(b -> repository.findByCode("OPT-1").orElseThrow()
                    .update("Changed by B", "Test", 3, null, null));               // commits version 1

            seenByA.update("Changed by A", "Test", 9, null, null);                 // stale version 0
        })).isInstanceOf(OptimisticLockingFailureException.class);

        Station stored = repository.findByCode("OPT-1").orElseThrow();
        assertThat(stored.getName()).isEqualTo("Changed by B");
        assertThat(stored.getVersion()).isEqualTo(1);
    }
}
