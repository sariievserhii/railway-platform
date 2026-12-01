package com.railway.line;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.railway.common.event.LineStatus;
import com.railway.common.event.LineStatusEvent;
import com.railway.common.event.Topics;
import com.railway.security.Roles;
import com.railway.security.test.TestJwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.convention.TestBean;

import jakarta.persistence.EntityManagerFactory;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import com.railway.test.containers.KafkaContainers;
import com.railway.test.containers.PostgresContainers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * station-service is deliberately NOT running here (no Eureka), so every station check goes through the
 * circuit breaker's fallback path -> lines are accepted with stationsVerified=false.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({PostgresContainers.class, KafkaContainers.class})
class LineApiIT {

    @Autowired MockMvcTester mvc;
    @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#decoder")
    JwtDecoder jwtDecoder; // service trusts the test key instead of fetching the gateway's JWKS
    @Autowired JsonMapper jsonMapper;
    @Autowired KafkaContainer kafka;
    @Autowired EntityManagerFactory emf;

    private String bearer(String user, String... roles) {
        return TestJwt.bearer(user, roles);
    }

    private static String lineBody(String code) {
        return """
                {"code":"%s","name":"Line %s","maxSpeedKmh":120,"electrified":true,
                 "stops":[{"stationCode":"A-%s","distanceKm":0},{"stationCode":"B-%s","distanceKm":50},
                          {"stationCode":"C-%s","distanceKm":90}]}""".formatted(code, code, code, code, code);
    }

    private void createLine(String code) {
        assertThat(mvc.post().uri("/api/lines").header(HttpHeaders.AUTHORIZATION, bearer("op", Roles.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(lineBody(code)))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void stationServiceDownFallsBackToUnverifiedLine() {
        var result = mvc.post().uri("/api/lines").header(HttpHeaders.AUTHORIZATION, bearer("op", Roles.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(lineBody("CB1")).exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED)
                .bodyJson().extractingPath("$.stationsVerified").isEqualTo(false);
    }

    @Test
    void onlyOperatorsMayCreateLines() {
        assertThat(mvc.post().uri("/api/lines").header(HttpHeaders.AUTHORIZATION, bearer("d", Roles.DISPATCHER))
                .contentType(MediaType.APPLICATION_JSON).content(lineBody("SEC1")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.get().uri("/api/lines")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void listingLinesWithStopsIsOneQuery() {
        for (int i = 0; i < 5; i++) {
            createLine("NP" + i);
        }
        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        assertThat(mvc.get().uri("/api/lines").header(HttpHeaders.AUTHORIZATION, bearer("v", Roles.VIEWER)))
                .hasStatusOk()
                .bodyJson().extractingPath("$.length()").asNumber().satisfies(n -> assertThat(n.intValue()).isGreaterThanOrEqualTo(5));
        assertThat(stats.getPrepareStatementCount()).as("lines + stops in one SQL").isEqualTo(1);
    }

    @Test
    void statusChangePublishesLineStatusEvent() {
        createLine("EV1");
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"), new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.LINE_EVENTS));

            assertThat(mvc.patch().uri("/api/lines/EV1/status").header(HttpHeaders.AUTHORIZATION, bearer("op", Roles.OPERATOR))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CLOSED\",\"reason\":\"bridge repair\"}"))
                    .hasStatusOk();

            LineStatusEvent received = null;
            long deadline = System.currentTimeMillis() + 20_000;
            while (received == null && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> rec : consumer.poll(Duration.ofMillis(500))) {
                    if ("EV1".equals(rec.key())) {
                        received = jsonMapper.readValue(rec.value(), LineStatusEvent.class);
                    }
                }
            }
            assertThat(received).isNotNull();
            assertThat(received.oldStatus()).isEqualTo(LineStatus.OPEN);
            assertThat(received.newStatus()).isEqualTo(LineStatus.CLOSED);
            assertThat(received.reason()).isEqualTo("bridge repair");
        }
    }
}
