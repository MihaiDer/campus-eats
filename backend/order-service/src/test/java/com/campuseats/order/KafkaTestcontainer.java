package com.campuseats.order;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.kafka.KafkaContainer;

/**
 * A real Kafka broker (KRaft, same image as docker-compose) for the tests. Kept apart from
 * TestcontainersConfiguration so that KafkaDownTest can start order-service without any Kafka.
 */
@TestConfiguration(proxyBeanMethods = false)
public class KafkaTestcontainer {

    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
        return new KafkaContainer("apache/kafka:4.4.0");
    }
}
