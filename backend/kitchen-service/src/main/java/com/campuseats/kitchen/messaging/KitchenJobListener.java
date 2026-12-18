package com.campuseats.kitchen.messaging;

import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import com.campuseats.kitchen.config.KitchenProperties;
import com.campuseats.kitchen.config.RabbitConfig;
import com.campuseats.kitchen.dto.KitchenJob;
import com.campuseats.kitchen.service.KitchenService;
import com.rabbitmq.client.Channel;

/**
 * Consumes kitchen jobs with MANUAL acknowledgment (spring.rabbitmq.listener.simple.acknowledge-mode).
 * RabbitMQ keeps a job until this class acks it; if the service dies mid-job, the job is redelivered.
 *
 * <ul>
 *   <li>success: ack, the job is removed from the queue</li>
 *   <li>failure, attempts left: send a copy (attempt + 1) to the retry queue, wait until RabbitMQ
 *       confirms it, then ack the original; after the retry delay RabbitMQ moves the copy back to
 *       kitchen.orders. If the copy is not confirmed, the original is dead-lettered instead of acked.</li>
 *   <li>failure, last attempt: reject without requeue, RabbitMQ dead-letters it to kitchen.orders.dlq</li>
 * </ul>
 * A job is never requeued directly, so a failing job cannot loop forever.
 */
@Component
public class KitchenJobListener {

    /** Our own header: which attempt this delivery is (1 when missing). */
    public static final String ATTEMPT_HEADER = "x-attempt";

    private static final Logger log = LoggerFactory.getLogger(KitchenJobListener.class);

    private final KitchenService kitchenService;
    private final RabbitTemplate rabbitTemplate;
    private final KitchenProperties properties;

    public KitchenJobListener(KitchenService kitchenService, RabbitTemplate rabbitTemplate,
                              KitchenProperties properties) {
        this.kitchenService = kitchenService;
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void onJob(KitchenJob job, Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        int attempt = attemptOf(message);
        try {
            kitchenService.prepare(job);
            channel.basicAck(deliveryTag, false);
        } catch (RuntimeException e) {
            if (attempt < properties.maxAttempts()) {
                log.warn("Order {}: attempt {}/{} failed ({}); retrying in {}",
                        job.orderId(), attempt, properties.maxAttempts(), e.getMessage(), properties.retryDelay());
                try {
                    sendRetryCopyAndWaitForConfirm(nextAttempt(message, attempt));
                } catch (RetryCopyNotConfirmedException notConfirmed) {
                    // The copy may not exist, so the original must not be acked (that would lose the job).
                    // Dead-letter it instead: it is kept in kitchen.orders.dlq and cannot loop.
                    log.error("Order {}: retry copy not confirmed ({}); sending the job to {}",
                            job.orderId(), notConfirmed.getMessage(), RabbitConfig.DEAD_LETTER_QUEUE);
                    channel.basicReject(deliveryTag, false);
                    return;
                }
                channel.basicAck(deliveryTag, false); // only now: RabbitMQ has confirmed the copy
            } else {
                log.error("Order {}: attempt {}/{} failed ({}); sending the job to {}",
                        job.orderId(), attempt, properties.maxAttempts(), e.getMessage(), RabbitConfig.DEAD_LETTER_QUEUE);
                channel.basicReject(deliveryTag, false); // requeue = false -> dead-letter exchange
            }
        }
    }

    /**
     * Publishes the copy and blocks until RabbitMQ confirms it (publisher confirms, see application.yml).
     * The copy counts as safe only if the broker acked it AND did not return it as unroutable
     * (mandatory = true: a message that reaches no queue is returned instead of silently dropped).
     */
    private void sendRetryCopyAndWaitForConfirm(Message copy) {
        CorrelationData confirmation = new CorrelationData();
        try {
            rabbitTemplate.send(RabbitConfig.EXCHANGE, RabbitConfig.RETRY_ROUTING_KEY, copy, confirmation);
            CorrelationData.Confirm confirm = confirmation.getFuture()
                    .get(properties.confirmTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!confirm.ack()) {
                throw new RetryCopyNotConfirmedException("nacked by the broker: " + confirm.reason());
            }
            if (confirmation.getReturned() != null) {
                throw new RetryCopyNotConfirmedException("unroutable: " + confirmation.getReturned().getReplyText());
            }
        } catch (AmqpException | ExecutionException | TimeoutException e) {
            throw new RetryCopyNotConfirmedException(e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RetryCopyNotConfirmedException("interrupted while waiting for the confirm");
        }
    }

    private static class RetryCopyNotConfirmedException extends RuntimeException {
        RetryCopyNotConfirmedException(String message) {
            super(message);
        }
    }

    private static int attemptOf(Message message) {
        Object value = message.getMessageProperties().getHeaders().get(ATTEMPT_HEADER);
        return value instanceof Number n ? n.intValue() : 1;
    }

    /** Same body and headers, attempt + 1, and an expiration so it leaves the retry queue after the delay. */
    private Message nextAttempt(Message message, int attempt) {
        return MessageBuilder.fromClonedMessage(message)
                .setHeader(ATTEMPT_HEADER, attempt + 1)
                .setExpiration(String.valueOf(properties.retryDelay().toMillis()))
                .build();
    }
}
