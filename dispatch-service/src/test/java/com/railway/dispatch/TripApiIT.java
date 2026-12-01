package com.railway.dispatch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.railway.common.event.Topics;
import com.railway.common.event.TripEvent;
import com.railway.common.event.TripEventType;
import com.railway.dispatch.domain.Train;
import com.railway.security.Roles;
import com.railway.security.test.TestJwt;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

class TripApiIT extends AbstractDispatchIT {

    @Autowired MockMvcTester mvc;

    /** the Testcontainers broker; KafkaProperties would still hold the yml default (a local dev broker) */
    @Autowired KafkaContainer kafka;
    @Autowired JsonMapper jsonMapper;

    private String bearer(String user, String... roles) {
        return TestJwt.bearer(user, roles);
    }

    private static String scheduleBody(String train) {
        return """
                {"trainNumber":"%s","lineCode":"L1","scheduledDeparture":"2026-12-01T08:00:00Z"}""".formatted(train);
    }

    @Test
    void viewerCanListTripsButCannotSchedule() {
        Train train = newTrain();
        String viewer = bearer("viewer", Roles.VIEWER);

        assertThat(mvc.get().uri("/api/trips").header(HttpHeaders.AUTHORIZATION, viewer)).hasStatusOk();
        assertThat(mvc.post().uri("/api/trips").header(HttpHeaders.AUTHORIZATION, viewer)
                .contentType(MediaType.APPLICATION_JSON).content(scheduleBody(train.getNumber())))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void operatorRoleIsNotEnoughToDriveTrips() {
        assertThat(mvc.post().uri("/api/trips/1/depart").header(HttpHeaders.AUTHORIZATION, bearer("op", Roles.OPERATOR)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void dispatcherDrivesTripAndEventsArePublishedToKafka() throws Exception {
        Train train = newTrain();
        String dispatcher = bearer("dispatcher", Roles.DISPATCHER);

        try (KafkaConsumer<String, String> consumer = testConsumer()) {
            consumer.subscribe(List.of(Topics.TRIP_EVENTS));

            var created = mvc.post().uri("/api/trips").header(HttpHeaders.AUTHORIZATION, dispatcher)
                    .contentType(MediaType.APPLICATION_JSON).content(scheduleBody(train.getNumber())).exchange();
            assertThat(created).hasStatus(HttpStatus.CREATED);
            long tripId = jsonMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

            assertThat(mvc.post().uri("/api/trips/{id}/depart", tripId).header(HttpHeaders.AUTHORIZATION, dispatcher))
                    .hasStatusOk();
            // illegal transition -> 409 with explanation
            assertThat(mvc.post().uri("/api/trips/{id}/depart", tripId).header(HttpHeaders.AUTHORIZATION, dispatcher))
                    .hasStatus(HttpStatus.CONFLICT);

            List<TripEventType> types = new ArrayList<>();
            List<String> seen = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 20_000;
            while (types.size() < 2 && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> rec : consumer.poll(Duration.ofMillis(500))) {
                    seen.add(rec.key() + "=" + rec.value());
                    TripEvent event = jsonMapper.readValue(rec.value(), TripEvent.class);
                    if (event.tripId() == tripId) {
                        assertThat(rec.key()).isEqualTo(String.valueOf(tripId)); // keyed by trip -> ordered per trip
                        types.add(event.type());
                    }
                }
            }
            assertThat(types).as("trip %d, records seen: %s", tripId, seen)
                    .containsExactly(TripEventType.SCHEDULED, TripEventType.DEPARTED);
        }
    }

    private KafkaConsumer<String, String> testConsumer() {
        return new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"),
                new StringDeserializer(), new StringDeserializer());
    }
}
