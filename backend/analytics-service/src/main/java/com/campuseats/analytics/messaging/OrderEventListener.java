package com.campuseats.analytics.messaging;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.campuseats.analytics.config.KafkaConfig;
import com.campuseats.analytics.dto.OrderEvent;
import com.campuseats.analytics.exception.InvalidEventException;
import com.campuseats.analytics.service.OrderEventService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the topic "order-events" in the consumer group "analytics".
 *
 * Offsets: ack-mode RECORD with auto-commit off (application.yml). The container commits a record's
 * offset only after this method returned normally, i.e. after OrderEventService's database
 * transaction committed. If the service is stopped before that, the record is read again after
 * the restart; processed_events makes that repeat harmless.
 *
 * If this method throws, the error handler (KafkaConfig) retries and then dead-letters the record.
 */
@Component
public class OrderEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);

    private final OrderEventService orderEventService;
    private final JsonMapper jsonMapper;

    public OrderEventListener(OrderEventService orderEventService, JsonMapper jsonMapper) {
        this.orderEventService = orderEventService;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = KafkaConfig.ORDER_EVENTS_TOPIC, groupId = KafkaConfig.CONSUMER_GROUP)
    public void onEvent(ConsumerRecord<String, String> record) {
        log.info("Received partition {} offset {} key {}", record.partition(), record.offset(), record.key());
        orderEventService.apply(parse(record.value()));
    }

    private OrderEvent parse(String json) {
        if (json == null) {
            throw new InvalidEventException("empty event");
        }
        try {
            return jsonMapper.readValue(json, OrderEvent.class);
        } catch (JacksonException e) {
            throw new InvalidEventException("not a valid order event: " + e.getOriginalMessage(), e);
        }
    }
}
