package com.railway.line;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;

import com.railway.security.Roles;
import com.railway.security.test.TestJwt;
import com.railway.test.containers.KafkaContainers;
import com.railway.test.containers.PostgresContainers;
import com.railway.test.jpa.QueryCounter;
import com.railway.test.jpa.QueryCounter.Counts;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * N+1 audit for every read path of {@code RailwayLine.stops}, measured through the real HTTP API:
 * the number of SQL statements must not grow with the number of lines, and no lazy fetch may happen.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({PostgresContainers.class, KafkaContainers.class})
class LineQueryCountIT {

    /** a station every line in this test passes through, so the ?station= filter matches all of them */
    private static final String HUB = "HUB-NPLUS1";

    @Autowired MockMvcTester mvc;
    @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#decoder")
    JwtDecoder jwtDecoder;
    @Autowired JsonMapper jsonMapper;
    @Autowired EntityManagerFactory emf;

    QueryCounter queries;
    /** static: JUnit creates a new instance per test method, but the database (and the codes in it) is shared */
    static int created;

    @BeforeEach
    void setUp() {
        queries = new QueryCounter(emf);
    }

    private void createLines(int count) {
        for (int i = 0; i < count; i++) {
            String code = "NQ" + (++created);
            String body = """
                    {"code":"%s","name":"Line %s","maxSpeedKmh":120,"electrified":true,
                     "stops":[{"stationCode":"%s","distanceKm":0},{"stationCode":"X-%s","distanceKm":40},
                              {"stationCode":"Y-%s","distanceKm":90}]}""".formatted(code, code, HUB, code, code);
            assertThat(mvc.post().uri("/api/lines").header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("op", Roles.OPERATOR))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).hasStatus(HttpStatus.CREATED);
        }
    }

    private JsonNode get(String uri) {
        var result = mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("v", Roles.VIEWER)).exchange();
        assertThat(result).hasStatusOk();
        return jsonMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private Map<String, Counts> measureAllReadPaths() {
        Map<String, Counts> counts = new LinkedHashMap<>();
        counts.put("GET /api/lines", queries.measure(() -> get("/api/lines")));
        counts.put("GET /api/lines?status=OPEN", queries.measure(() -> get("/api/lines?status=OPEN")));
        counts.put("GET /api/lines?station=" + HUB, queries.measure(() -> get("/api/lines?station=" + HUB)));
        counts.put("GET /api/lines/NQ1", queries.measure(() -> get("/api/lines/NQ1")));
        return counts;
    }

    @Test
    void everyReadPathCostsOneStatementRegardlessOfHowManyLinesExist() {
        createLines(1);
        Map<String, Counts> few = measureAllReadPaths();
        createLines(15);
        Map<String, Counts> many = measureAllReadPaths();

        few.forEach((path, before) -> {
            Counts after = many.get(path);
            assertThat(after.statements()).as("%s: statements with 1 vs 16 lines", path).isEqualTo(before.statements());
            assertThat(after.statements()).as("%s: lines + stops in one SQL", path).isEqualTo(1);
            assertThat(after.lazyFetches()).as("%s: lazy fetches (N+1)", path).isZero();
        });
    }

    /**
     * {@code ?station=} filters on {@code stops} AND fetches {@code stops}. If the fetch reused the filtering
     * join, every line would come back with only the matching stop: a silent data bug, not just a slow query.
     */
    @Test
    void stationFilterReturnsEveryStopOfEachLineNotJustTheMatchingOne() {
        createLines(3);

        JsonNode lines = get("/api/lines?station=" + HUB);

        assertThat(lines.size()).isGreaterThanOrEqualTo(3);
        for (JsonNode line : lines) {
            assertThat(line.get("stops").size()).as("stops of %s", line.get("code").asString()).isEqualTo(3);
        }
    }

    private static String lineWithStops(String code, int stops) {
        StringBuilder json = new StringBuilder();
        for (int i = 0; i < stops; i++) {
            json.append(i == 0 ? "" : ",").append("{\"stationCode\":\"S%d-%s\",\"distanceKm\":%d}".formatted(i, code, i * 10));
        }
        return """
                {"code":"%s","name":"Line %s","maxSpeedKmh":120,"electrified":true,"stops":[%s]}""".formatted(code, code, json);
    }

    private Counts measureCreate(String code, int stops) {
        return queries.measure(() -> assertThat(mvc.post().uri("/api/lines")
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("op", Roles.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(lineWithStops(code, stops))).hasStatus(HttpStatus.CREATED));
    }

    /** Saving a line writes its stops in one JDBC batch, not one round trip per stop ("N+1 on the write side"). */
    @Test
    void savingALineCostsTheSameForFewOrManyStops() {
        Counts fewStops = measureCreate("NQW3", 3);
        Counts manyStops = measureCreate("NQW15", 15);

        assertThat(manyStops.statements()).as("statements for 3 vs 15 stops").isEqualTo(fewStops.statements());
    }

    @Test
    void writePathsTriggerNoLazyFetches() {
        createLines(1);
        String code = "NQ" + created;

        Counts statusChange = queries.measure(() -> assertThat(mvc.patch().uri("/api/lines/" + code + "/status")
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("op", Roles.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"MAINTENANCE\"}")).hasStatusOk());

        assertThat(statusChange.lazyFetches()).as("status change").isZero();
        assertThat(statusChange.statements()).as("status change: load line+stops, update line").isEqualTo(2);
    }
}
