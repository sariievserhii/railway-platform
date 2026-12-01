package com.railway.dispatch;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.railway.dispatch.domain.LineState;
import com.railway.dispatch.service.port.LineDirectory;
import com.railway.dispatch.service.port.LineInfo;
import com.railway.dispatch.domain.Train;
import com.railway.dispatch.domain.TrainRepository;

import com.railway.test.containers.KafkaContainers;
import com.railway.test.containers.PostgresContainers;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.convention.TestBean;

/**
 * Shared Spring context for all dispatch ITs (one Postgres + one Kafka container, started once).
 * line-service (the LineDirectory port) is replaced by a mock: these tests are about dispatch-service's own behaviour.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({PostgresContainers.class, KafkaContainers.class})
abstract class AbstractDispatchIT {

    static final LineInfo LINE_L1 = new LineInfo("L1", LineState.OPEN, List.of("KYIV-PAS", "VINNYTSIA", "LVIV"));

    @MockitoBean
    LineDirectory lines; // the port, not the HTTP adapter

    @TestBean(name = "jwtDecoder", methodName = "com.railway.security.test.TestJwt#decoder")
    JwtDecoder jwtDecoder; // service trusts the test key instead of fetching the gateway's JWKS

    @Autowired
    TrainRepository trainRepository;

    @BeforeEach
    void stubLineService() {
        given(lines.findLine(anyString())).willReturn(Optional.of(LINE_L1));
    }

    /** unique train per test so tests don't interfere through shared data */
    Train newTrain() {
        String number = "T-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return trainRepository.save(new Train(number, Train.Type.INTERCITY, 500));
    }
}
