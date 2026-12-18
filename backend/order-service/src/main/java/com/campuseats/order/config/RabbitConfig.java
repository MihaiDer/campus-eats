package com.campuseats.order.config;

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
 * RabbitMQ setup of the producer side (see docs/PLAN.md section 5.1).
 *
 * Spring's RabbitAdmin declares these beans on the broker when the first connection opens.
 * Declaring is idempotent, and kitchen-service declares the same work queue, so the queue exists
 * whichever service starts first and no job is dropped as "unroutable".
 * The queue arguments must be identical in both services, otherwise RabbitMQ refuses the
 * declaration with PRECONDITION_FAILED.
 */
@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "kitchen";
    public static final String ROUTING_KEY = "order.prepare";
    public static final String QUEUE = "kitchen.orders";

    // Owned by kitchen-service; only referenced here by name in the queue arguments
    static final String DEAD_LETTER_EXCHANGE = "kitchen.dlx";
    static final String DEAD_LETTER_ROUTING_KEY = "kitchen.orders.dlq";

    @Bean
    DirectExchange kitchenExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    @Bean
    Queue kitchenOrdersQueue() {
        return QueueBuilder.durable(QUEUE)
                .withArguments(Map.of(
                        "x-dead-letter-exchange", DEAD_LETTER_EXCHANGE,
                        "x-dead-letter-routing-key", DEAD_LETTER_ROUTING_KEY))
                .build();
    }

    @Bean
    Binding kitchenOrdersBinding(Queue kitchenOrdersQueue, DirectExchange kitchenExchange) {
        return BindingBuilder.bind(kitchenOrdersQueue).to(kitchenExchange).with(ROUTING_KEY);
    }

    /** Jobs are sent as JSON. Spring Boot plugs this converter into the RabbitTemplate. */
    @Bean
    MessageConverter jsonMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
