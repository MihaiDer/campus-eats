package com.campuseats.order.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Kafka setup of the producer side (see docs/PLAN.md section 5.2).
 *
 * Spring Boot's KafkaAdmin creates the topic at startup if it does not exist yet (the broker's own
 * auto-creation is switched off). analytics-service declares the same topic, so it exists whichever
 * service starts first.
 */
@Configuration
public class KafkaConfig {

    /** The one topic for all order events, keyed by orderId. */
    public static final String ORDER_EVENTS_TOPIC = "order-events";

    @Bean
    NewTopic orderEventsTopic() {
        // 3 partitions: up to 3 consumers of one group can read in parallel.
        // 1 replica: there is only one broker.
        return TopicBuilder.name(ORDER_EVENTS_TOPIC).partitions(3).replicas(1).build();
    }
}
