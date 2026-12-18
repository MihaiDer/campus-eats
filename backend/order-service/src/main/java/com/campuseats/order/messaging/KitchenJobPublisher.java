package com.campuseats.order.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.campuseats.order.config.RabbitConfig;
import com.campuseats.order.dto.KitchenJob;
import com.campuseats.order.service.OrderPlacedEvent;

/**
 * Sends the kitchen job to RabbitMQ, but only AFTER the order transaction has committed.
 * If the transaction rolls back, this method is never called, so the kitchen never receives
 * a job for an order that does not exist.
 */
@Component
public class KitchenJobPublisher {

    private static final Logger log = LoggerFactory.getLogger(KitchenJobPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public KitchenJobPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    // After the Kafka order.created event (OrderEventKafkaPublisher has @Order(1)), so that event is
    // queued before the kitchen can change the status
    @Order(2)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPlaced(OrderPlacedEvent event) {
        KitchenJob job = KitchenJob.from(event.order());
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING_KEY, job);
            log.info("Kitchen job sent for order {}", job.orderId());
        } catch (AmqpException e) {
            // The order is already saved. Without a transactional outbox the job is lost and the
            // order stays PENDING (known limitation, docs/PLAN.md section 7).
            log.error("Could not send kitchen job for order {}: {}", job.orderId(), e.getMessage());
        }
    }
}
