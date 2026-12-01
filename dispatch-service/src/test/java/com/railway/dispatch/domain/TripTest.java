package com.railway.dispatch.domain;

import com.railway.support.error.BusinessRuleViolationException;
import com.railway.support.error.InvalidRequestException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

class TripTest {

    private static final List<String> ROUTE = List.of("KYIV-PAS", "VINNYTSIA", "LVIV");

    @Test
    void fullLifecycleMovesTrainThroughStatuses() {
        Train train = new Train("IC-743", Train.Type.INTERCITY, 580);
        Instant scheduled = Instant.parse("2026-12-01T08:00:00Z");

        Trip trip = new Trip(train, "L1", ROUTE, scheduled);
        assertThat(train.getStatus()).isEqualTo(Train.Status.ASSIGNED);
        assertThat(trip.getCurrentStationCode()).isEqualTo("KYIV-PAS");

        trip.depart(scheduled.plus(Duration.ofMinutes(7)));
        assertThat(trip.getStatus()).isEqualTo(Trip.Status.DEPARTED);
        assertThat(trip.getDelayMinutes()).isEqualTo(7);
        assertThat(train.getStatus()).isEqualTo(Train.Status.IN_SERVICE);

        trip.reportPosition("VINNYTSIA");
        trip.addDelay(5);
        assertThat(trip.getDelayMinutes()).isEqualTo(12);

        trip.arrive(scheduled.plus(Duration.ofHours(5)));
        assertThat(trip.getStatus()).isEqualTo(Trip.Status.ARRIVED);
        assertThat(trip.getCurrentStationCode()).isEqualTo("LVIV");
        assertThat(train.getStatus()).isEqualTo(Train.Status.AVAILABLE);
    }

    @Test
    void trainCannotBeDoubleBooked() {
        Train train = new Train("IC-91", Train.Type.INTERCITY, 600);
        new Trip(train, "L1", ROUTE, Instant.now());

        assertThatThrownBy(() -> new Trip(train, "L2", ROUTE, Instant.now()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("ASSIGNED");
    }

    @Test
    void positionMustMoveForwardAlongRoute() {
        Trip trip = new Trip(new Train("R-1", Train.Type.REGIONAL, 300), "L1", ROUTE, Instant.now());
        trip.depart(Instant.now());
        trip.reportPosition("VINNYTSIA");

        assertThatThrownBy(() -> trip.reportPosition("KYIV-PAS")).isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> trip.reportPosition("ODESA-HOL")).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void cancellingReleasesTrainAndBlocksFurtherMovement() {
        Train train = new Train("IC-1", Train.Type.INTERCITY, 500);
        Trip trip = new Trip(train, "L1", ROUTE, Instant.now());

        trip.cancel("line closed");

        assertThat(trip.getStatus()).isEqualTo(Trip.Status.CANCELLED);
        assertThat(train.getStatus()).isEqualTo(Train.Status.AVAILABLE);
        assertThatThrownBy(() -> trip.depart(Instant.now())).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void cannotSendTrainToMaintenanceWhileAssigned() {
        Train train = new Train("IC-2", Train.Type.INTERCITY, 500);
        new Trip(train, "L1", ROUTE, Instant.now());

        assertThatThrownBy(() -> train.setMaintenance(true)).isInstanceOf(BusinessRuleViolationException.class);
    }
}
