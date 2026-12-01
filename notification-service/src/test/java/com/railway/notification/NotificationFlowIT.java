package com.railway.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;

import com.railway.common.event.Topics;
import com.railway.common.event.TripEvent;
import com.railway.common.event.TripEventType;
import com.railway.notification.domain.Notification;
import com.railway.notification.domain.NotificationRepository;
import com.railway.security.Roles;
import com.railway.security.test.TestJwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.convention.TestBean;

import com.railway.test.containers.KafkaContainers;
import com.railway.test.containers.PostgresContainers;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.json.JsonMapper;

/** Kafka (Testcontainers) -> listener -> PostgreSQL (Testcontainers) -> secured REST API. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({PostgresContainers.class, KafkaContainers.class})
class NotificationFlowIT {

    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired JsonMapper jsonMapper;
    @Autowired NotificationRepository repository;
    @Autowired MockMvcTester mvc;
    @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#decoder")
    JwtDecoder jwtDecoder; // service trusts the test key instead of fetching the gateway's JWKS

    @Test
    void tripEventBecomesNotificationAndRedeliveryIsIgnored() throws Exception {
        TripEvent delayed = TripEvent.of(4242L, "IC-743", "L1", TripEventType.DELAYED, "VINNYTSIA", 45, "IC-743 delayed by 45 min");
        String json = jsonMapper.writeValueAsString(delayed);

        kafkaTemplate.send(Topics.TRIP_EVENTS, "4242", json).get();
        kafkaTemplate.send(Topics.TRIP_EVENTS, "4242", json).get(); // at-least-once delivery: same event again

        waitUntil(() -> repository.existsByEventId(delayed.eventId()));
        // the duplicate must never be stored: exactly one notification, and it stays one for 1.5 s
        Awaitility.await().during(Duration.ofMillis(1500)).atMost(Duration.ofSeconds(5)).until(() ->
                repository.findByCategoryAndReferenceOrderByOccurredAt(Notification.Category.TRIP, "4242").size() == 1);

        List<Notification> stored = repository.findByCategoryAndReferenceOrderByOccurredAt(Notification.Category.TRIP, "4242");
        assertThat(stored).hasSize(1);
        assertThat(stored.getFirst().getSeverity()).isEqualTo(Notification.Severity.CRITICAL); // >= 30 min delay

        assertThat(mvc.get().uri("/api/notifications/trips/4242")
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("viewer", Roles.VIEWER)))
                .hasStatusOk()
                .bodyJson().extractingPath("$[0].message").asString().contains("delayed by 45 min");
    }

    @Test
    void apiRequiresAuthentication() {
        assertThat(mvc.get().uri("/api/notifications")).hasStatus(401);
    }

    private static void waitUntil(BooleanSupplier condition) {
        Awaitility.await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200))
                .until(condition::getAsBoolean);
    }
}
