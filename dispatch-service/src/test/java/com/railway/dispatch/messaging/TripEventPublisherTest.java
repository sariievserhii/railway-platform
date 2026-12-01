package com.railway.dispatch.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.railway.common.event.TripEvent;
import com.railway.common.event.TripEventType;
import com.railway.dispatch.domain.TripChange;
import com.railway.dispatch.domain.TripChanged;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The domain -> published contract translation: consumers must keep seeing exactly what they saw before. */
class TripEventPublisherTest {

    @ParameterizedTest
    @EnumSource(TripChange.class)
    void everyDomainChangeIsPublishedUnderTheSameName(TripChange change) {
        assertThat(TripEventPublisher.toContract(change).name()).isEqualTo(change.name());
    }

    @Test
    void everyContractTypeIsProducedByExactlyOneDomainChange() {
        assertThat(TripChange.values()).hasSameSizeAs(TripEventType.values());
    }

    @Test
    void domainEventBecomesAContractEventWithAllFields() {
        TripEvent event = TripEventPublisher.toContract(
                new TripChanged(7L, "IC-743", "L1", TripChange.DELAYED, "VINNYTSIA", 15, "IC-743 delayed by 15 min"));

        assertThat(event.tripId()).isEqualTo(7L);
        assertThat(event.trainNumber()).isEqualTo("IC-743");
        assertThat(event.lineCode()).isEqualTo("L1");
        assertThat(event.type()).isEqualTo(TripEventType.DELAYED);
        assertThat(event.stationCode()).isEqualTo("VINNYTSIA");
        assertThat(event.delayMinutes()).isEqualTo(15);
        assertThat(event.message()).isEqualTo("IC-743 delayed by 15 min");
        assertThat(event.eventId()).isNotNull();
        assertThat(event.occurredAt()).isNotNull();
    }
}
