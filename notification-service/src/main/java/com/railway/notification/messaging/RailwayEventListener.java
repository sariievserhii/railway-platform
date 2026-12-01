package com.railway.notification.messaging;

import com.railway.common.event.LineStatusEvent;
import com.railway.common.event.Topics;
import com.railway.common.event.TripEvent;
import com.railway.notification.service.NotificationRecorder;

import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Kafka adapter only: decodes events and hands them to {@link NotificationRecorder}. */
@Component
@RequiredArgsConstructor
public class RailwayEventListener {

    private final NotificationRecorder recorder;
    private final JsonMapper jsonMapper;

    @KafkaListener(topics = Topics.TRIP_EVENTS, groupId = "notification-service")
    public void onTripEvent(String payload) {
        recorder.record(jsonMapper.readValue(payload, TripEvent.class));
    }

    @KafkaListener(topics = Topics.LINE_EVENTS, groupId = "notification-service")
    public void onLineEvent(String payload) {
        recorder.record(jsonMapper.readValue(payload, LineStatusEvent.class));
    }
}
