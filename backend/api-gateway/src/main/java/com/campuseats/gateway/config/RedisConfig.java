package com.campuseats.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import com.campuseats.gateway.messaging.OrderStatusRedisListener;

/**
 * Subscribes this replica to the Redis channel "order-status". Redis Pub/Sub delivers each message
 * to EVERY subscriber, so all gateway replicas get all status changes. If the connection to Redis
 * is lost, the container keeps trying to subscribe again.
 */
@Configuration
public class RedisConfig {

    public static final String ORDER_STATUS_CHANNEL = "order-status";

    @Bean
    RedisMessageListenerContainer redisListenerContainer(RedisConnectionFactory connectionFactory,
                                                         OrderStatusRedisListener listener) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(listener, new ChannelTopic(ORDER_STATUS_CHANNEL));
        return container;
    }
}
