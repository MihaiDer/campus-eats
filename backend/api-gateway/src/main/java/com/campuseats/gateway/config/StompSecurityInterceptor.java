package com.campuseats.gateway.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Security rules for STOMP frames coming from clients (docs/PLAN.md section 5.4):
 * <ul>
 *   <li>CONNECT needs header "Authorization: Bearer &lt;jwt&gt;", checked with the same JwtDecoder as
 *       the REST API. The session's user becomes the token subject, i.e. the user id.</li>
 *   <li>SUBSCRIBE is allowed only to /user/queue/orders, and only after a successful CONNECT.</li>
 *   <li>SEND is always refused: notifications go from the server to the client only.</li>
 * </ul>
 * Throwing an exception here stops the frame; Spring answers with a STOMP ERROR frame and closes
 * the connection.
 */
@Component
public class StompSecurityInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(StompSecurityInterceptor.class);
    private static final String BEARER = "Bearer ";

    private final JwtDecoder jwtDecoder;

    public StompSecurityInterceptor(JwtDecoder jwtDecoder) {
        this.jwtDecoder = jwtDecoder;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (stomp == null || stomp.getCommand() == null) {
            return message; // e.g. a heartbeat
        }
        StompCommand command = stomp.getCommand();
        switch (command) {
            case CONNECT, STOMP -> stomp.setUser(authenticate(stomp.getFirstNativeHeader("Authorization")));
            case SUBSCRIBE -> {
                if (stomp.getUser() == null) {
                    throw new MessageDeliveryException("Not connected");
                }
                if (!WebSocketConfig.USER_ORDERS_DESTINATION.equals(stomp.getDestination())) {
                    log.warn("User {} tried to subscribe to {}", stomp.getUser().getName(), stomp.getDestination());
                    throw new MessageDeliveryException("Subscription not allowed: " + stomp.getDestination());
                }
            }
            case SEND -> throw new MessageDeliveryException("Clients cannot send messages");
            default -> {
                // UNSUBSCRIBE, DISCONNECT, ACK, NACK: harmless
            }
        }
        return message;
    }

    private JwtAuthenticationToken authenticate(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER)) {
            throw new MessageDeliveryException("Missing Bearer token");
        }
        try {
            Jwt jwt = jwtDecoder.decode(authorization.substring(BEARER.length()));
            return new JwtAuthenticationToken(jwt); // getName() = "sub" claim = user id
        } catch (JwtException e) {
            throw new MessageDeliveryException("Invalid token");
        }
    }
}
