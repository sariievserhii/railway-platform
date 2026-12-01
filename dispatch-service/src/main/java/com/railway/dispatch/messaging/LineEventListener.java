package com.railway.dispatch.messaging;

import com.railway.common.event.LineStatusEvent;
import com.railway.common.event.Topics;
import com.railway.dispatch.client.LineContract;
import com.railway.dispatch.service.LineClosureService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kafka adapter only: decodes line events, translates them into dispatch's terms and hands them to
 * {@link LineClosureService}, which owns the policy.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class LineEventListener {

    private final LineClosureService lineClosure;
    private final JsonMapper jsonMapper;

    @KafkaListener(topics = Topics.LINE_EVENTS, groupId = "dispatch-service")
    public void onLineEvent(String payload) {
        LineStatusEvent event = jsonMapper.readValue(payload, LineStatusEvent.class);
        int cancelled = lineClosure.onLineStatusChanged(event.lineCode(), LineContract.toState(event.newStatus()),
                event.reason(), event.occurredAt());
        log.info("Line {} changed {} -> {}: {} scheduled trips cancelled",
                event.lineCode(), event.oldStatus(), event.newStatus(), cancelled);
    }
}
