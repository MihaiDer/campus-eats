package com.campuseats.analytics.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.FixedBackOff;

import com.campuseats.analytics.exception.InvalidEventException;

/**
 * Kafka setup of the consumer side (docs/PLAN.md section 5.2).
 */
@Configuration
public class KafkaConfig {

    public static final String ORDER_EVENTS_TOPIC = "order-events";
    public static final String DEAD_LETTER_TOPIC = "order-events.DLT";
    public static final String CONSUMER_GROUP = "analytics";

    /** An invalid event is tried 3 times in total (1 + 2 retries, 1 s apart), then dead-lettered. */
    static final long RETRY_INTERVAL_MS = 1000;
    static final long MAX_RETRIES = 2;
    /** While the database is down, the same event is retried every 5 s until it works. */
    static final long DATABASE_DOWN_RETRY_INTERVAL_MS = 5000;

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    // Same declaration as in order-service, so the topic exists whichever service starts first
    @Bean
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(ORDER_EVENTS_TOPIC).partitions(3).replicas(1).build();
    }

    // Same partition count: a dead event keeps its partition number
    @Bean
    NewTopic deadLetterTopic() {
        return TopicBuilder.name(DEAD_LETTER_TOPIC).partitions(3).replicas(1).build();
    }

    /**
     * Used by the @KafkaListener container (Spring Boot plugs this bean in).
     *
     * When the listener throws:
     * - the record is retried a limited number of times (the partition waits meanwhile, to keep order);
     * - then it is published to "order-events.DLT" (same key and value, plus headers with the
     *   exception) and its offset is committed, so the following events are processed;
     * - exception: if the DATABASE is unreachable, the event itself is fine, so it is retried until the
     *   database is back instead of being dead-lettered. The offset is not committed before that.
     */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<Object, Object> kafkaTemplate) {
        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) -> {
                    log.error("Event at {}-{} offset {} failed {} times; sending it to {}: {}", record.topic(),
                            record.partition(), record.offset(), MAX_RETRIES + 1, DEAD_LETTER_TOPIC,
                            rootMessage(exception));
                    return new TopicPartition(DEAD_LETTER_TOPIC, record.partition());
                });
        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(RETRY_INTERVAL_MS, MAX_RETRIES));
        // null = use the default back-off above
        handler.setBackOffFunction((record, exception) -> isDatabaseDown(exception)
                ? new FixedBackOff(DATABASE_DOWN_RETRY_INTERVAL_MS, FixedBackOff.UNLIMITED_ATTEMPTS)
                : null);
        return handler;
    }

    static boolean isDatabaseDown(Throwable exception) {
        for (Throwable t = exception; t != null; t = t.getCause()) {
            if (t instanceof CannotCreateTransactionException || t instanceof DataAccessResourceFailureException
                    || t instanceof TransientDataAccessException || t instanceof RecoverableDataAccessException) {
                return true;
            }
        }
        return false;
    }

    /** Our own message if the event was invalid, otherwise the message of the root cause. */
    private static String rootMessage(Throwable exception) {
        Throwable t = exception;
        while (!(t instanceof InvalidEventException) && t.getCause() != null) {
            t = t.getCause();
        }
        return t.getMessage();
    }
}
