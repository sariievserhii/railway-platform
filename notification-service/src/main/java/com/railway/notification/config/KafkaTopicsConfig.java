package com.railway.notification.config;

import com.railway.common.event.Topics;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Consumers declare the topics they subscribe to as well, so the topic always exists with the
 * right partition count no matter which service starts first.
 */
@Configuration
public class KafkaTopicsConfig {

    @Bean
    NewTopic tripEventsTopic() {
        return TopicBuilder.name(Topics.TRIP_EVENTS).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic lineEventsTopic() {
        return TopicBuilder.name(Topics.LINE_EVENTS).partitions(3).replicas(1).build();
    }
}
