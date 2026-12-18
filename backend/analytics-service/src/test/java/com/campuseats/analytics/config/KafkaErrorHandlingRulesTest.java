package com.campuseats.analytics.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.transaction.CannotCreateTransactionException;

import com.campuseats.analytics.exception.InvalidEventException;

/**
 * Which failures are retried until the database is back, and which end in the dead-letter topic.
 */
class KafkaErrorHandlingRulesTest {

    @Test
    void databaseUnreachableIsRetriedUntilItWorks() {
        var noConnection = new CannotCreateTransactionException("Could not open JPA EntityManager for transaction");
        assertThat(KafkaConfig.isDatabaseDown(new ListenerExecutionFailedException("failed", noConnection))).isTrue();
    }

    @Test
    void invalidEventsAndDataErrorsAreDeadLettered() {
        assertThat(KafkaConfig.isDatabaseDown(
                new ListenerExecutionFailedException("failed", new InvalidEventException("unknown eventType x")))).isFalse();
        assertThat(KafkaConfig.isDatabaseDown(new DataIntegrityViolationException("value too long"))).isFalse();
    }
}
