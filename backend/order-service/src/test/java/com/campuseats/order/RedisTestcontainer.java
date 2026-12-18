package com.campuseats.order;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;

/**
 * A real Redis for the tests. Kept apart from TestcontainersConfiguration so that RedisDownTest
 * can start order-service without any Redis.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedisTestcontainer {

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>("redis:8.8-alpine").withExposedPorts(6379);
    }
}
