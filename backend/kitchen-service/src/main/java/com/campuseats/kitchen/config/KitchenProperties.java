package com.campuseats.kitchen.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under "app.kitchen" in application.yml.
 *
 * @param orderServiceUrl base URL of order-service (Docker network)
 * @param preparationTime simulated time between PREPARING and READY
 * @param maxAttempts     how many times a job is tried before it goes to the dead-letter queue
 * @param retryDelay      how long a failed job waits in the retry queue before the next attempt
 * @param confirmTimeout  how long to wait for RabbitMQ to confirm the retry copy
 */
@ConfigurationProperties("app.kitchen")
public record KitchenProperties(String orderServiceUrl, Duration preparationTime, int maxAttempts,
                                Duration retryDelay, Duration confirmTimeout) {
}
