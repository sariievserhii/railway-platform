package com.railway.line.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.railway.common.event.LineStatusEvent;
import com.railway.line.domain.LineStatus;
import com.railway.line.domain.LineStatusChanged;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The domain -> published contract translation: consumers must keep seeing exactly what they saw before. */
class LineEventPublisherTest {

    @ParameterizedTest
    @EnumSource(LineStatus.class)
    void everyDomainStatusIsPublishedUnderTheSameName(LineStatus status) {
        assertThat(LineEventPublisher.toContract(status).name()).isEqualTo(status.name());
    }

    @ParameterizedTest
    @EnumSource(LineStatus.class)
    void trafficRuleAgreesWithTheContract(LineStatus status) {
        assertThat(LineEventPublisher.toContract(status).acceptsTraffic()).isEqualTo(status.acceptsTraffic());
    }

    @Test
    void domainEventBecomesAContractEventWithAllFields() {
        LineStatusEvent event = LineEventPublisher.toContract(
                new LineStatusChanged("L2", "Kyiv - Odesa", LineStatus.OPEN, LineStatus.MAINTENANCE, "track renewal"));

        assertThat(event.lineCode()).isEqualTo("L2");
        assertThat(event.lineName()).isEqualTo("Kyiv - Odesa");
        assertThat(event.oldStatus()).isEqualTo(com.railway.common.event.LineStatus.OPEN);
        assertThat(event.newStatus()).isEqualTo(com.railway.common.event.LineStatus.MAINTENANCE);
        assertThat(event.reason()).isEqualTo("track renewal");
        assertThat(event.eventId()).isNotNull();
        assertThat(event.occurredAt()).isNotNull();
    }
}
