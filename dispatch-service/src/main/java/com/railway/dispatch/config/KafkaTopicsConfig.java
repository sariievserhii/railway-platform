package com.railway.dispatch.config;

import com.railway.common.event.Topics;
import com.railway.support.outbox.OutboxConfiguration;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Topics this service produces to or consumes from, declared so they exist with 3 partitions no matter which
 * service starts first.
 */
@Configuration(proxyBeanMethods = false)
@Import(OutboxConfiguration.class) // events leave this service through the transactional outbox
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
