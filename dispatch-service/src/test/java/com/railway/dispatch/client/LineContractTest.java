package com.railway.dispatch.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.railway.common.event.LineStatus;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** line-service's published status -> dispatch's own LineState: same meaning, same traffic rule. */
class LineContractTest {

    @ParameterizedTest
    @EnumSource(LineStatus.class)
    void everyPublishedStatusMapsToTheSameState(LineStatus status) {
        assertThat(LineContract.toState(status).name()).isEqualTo(status.name());
    }

    @ParameterizedTest
    @EnumSource(LineStatus.class)
    void trafficRuleAgreesWithLineService(LineStatus status) {
        assertThat(LineContract.toState(status).acceptsTraffic()).isEqualTo(status.acceptsTraffic());
    }
}
