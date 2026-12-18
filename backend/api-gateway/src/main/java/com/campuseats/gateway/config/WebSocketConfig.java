package com.campuseats.gateway.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * STOMP over plain WebSocket (no SockJS) at /ws (docs/PLAN.md section 5.4).
 *
 * The in-memory "simple broker" only knows the sessions connected to THIS replica. That is enough,
 * because every replica receives every Redis message and delivers it to its own sessions.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    public static final String USER_ORDERS_DESTINATION = "/user/queue/orders";

    private final GatewayProperties properties;
    private final StompSecurityInterceptor stompSecurityInterceptor;

    public WebSocketConfig(GatewayProperties properties, StompSecurityInterceptor stompSecurityInterceptor) {
        this.properties = properties;
        this.stompSecurityInterceptor = stompSecurityInterceptor;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // The browser handshake is refused (403) unless it comes from the shell frontend
        registry.addEndpoint("/ws").setAllowedOrigins(properties.cors().allowedOrigin());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue");
        // "/user/queue/orders" is resolved per user: each user only gets their own messages
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        // Every frame sent by a client passes this check first
        registration.interceptors(stompSecurityInterceptor);
    }
}
