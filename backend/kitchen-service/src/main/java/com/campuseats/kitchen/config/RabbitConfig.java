package com.campuseats.kitchen.config;

import java.util.Map;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.json.JsonMapper;

/**
 * RabbitMQ topology of the kitchen (docs/PLAN.md section 5.1). Declared on the broker at startup.
 *
 * <pre>
 *   order-service --order.prepare--> [kitchen] --> kitchen.orders --> KitchenJobListener
 *                                        ^                |  rejected after the last attempt
 *          after the retry delay expires |                v
 *                         kitchen.orders.retry      [kitchen.dlx] --> kitchen.orders.dlq
 *                                        ^
 *                 failed attempt (listener republishes with routing key order.retry)
 * </pre>
 */
@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "kitchen";
    public static final String ROUTING_KEY = "order.prepare";
    public static final String QUEUE = "kitchen.orders";

    public static final String RETRY_ROUTING_KEY = "order.retry";
    public static final String RETRY_QUEUE = "kitchen.orders.retry";

    public static final String DEAD_LETTER_EXCHANGE = "kitchen.dlx";
    public static final String DEAD_LETTER_QUEUE = "kitchen.orders.dlq";

    @Bean
    DirectExchange kitchenExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    /**
     * The work queue. A message rejected with requeue=false is "dead-lettered" by RabbitMQ to
     * kitchen.dlx. Same arguments as in order-service, which declares this queue too.
     */
    @Bean
    Queue kitchenOrdersQueue() {
        return QueueBuilder.durable(QUEUE)
                .withArguments(Map.of(
                        "x-dead-letter-exchange", DEAD_LETTER_EXCHANGE,
                        "x-dead-letter-routing-key", DEAD_LETTER_QUEUE))
                .build();
    }

    @Bean
    Binding kitchenOrdersBinding() {
        return BindingBuilder.bind(kitchenOrdersQueue()).to(kitchenExchange()).with(ROUTING_KEY);
    }

    /**
     * Waiting room for failed jobs. Nobody consumes it: each message carries an expiration
     * (the retry delay); when it expires RabbitMQ dead-letters it back to the work queue.
     */
    @Bean
    Queue retryQueue() {
        return QueueBuilder.durable(RETRY_QUEUE)
                .withArguments(Map.of(
                        "x-dead-letter-exchange", EXCHANGE,
                        "x-dead-letter-routing-key", ROUTING_KEY))
                .build();
    }

    @Bean
    Binding retryBinding() {
        return BindingBuilder.bind(retryQueue()).to(kitchenExchange()).with(RETRY_ROUTING_KEY);
    }

    @Bean
    DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    /** Jobs that failed every attempt end here and stay until an admin moves them. */
    @Bean
    Queue deadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    Binding deadLetterBinding() {
        return BindingBuilder.bind(deadLetterQueue()).to(deadLetterExchange()).with(DEAD_LETTER_QUEUE);
    }

    /** Jobs are JSON. Spring Boot plugs this converter into the listener and the RabbitTemplate. */
    @Bean
    MessageConverter jsonMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
