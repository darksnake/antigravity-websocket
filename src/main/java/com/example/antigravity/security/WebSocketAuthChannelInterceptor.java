package com.example.antigravity.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Authenticates STOMP CONNECT frames using a JWT Bearer token and enforces role-based
 * authorization on incoming STOMP SEND frames.
 */
@Component
public class WebSocketAuthChannelInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(WebSocketAuthChannelInterceptor.class);
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;

    public WebSocketAuthChannelInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command)) {
            authenticateConnect(accessor);
        } else if (StompCommand.SEND.equals(command)) {
            authorizeSend(accessor);
        } else if (StompCommand.SUBSCRIBE.equals(command)) {
            requireAuthenticated(accessor);
        }

        return message;
    }

    private void authenticateConnect(StompHeaderAccessor accessor) {
        String authHeader = accessor.getFirstNativeHeader("Authorization");
        if (authHeader == null) {
            authHeader = accessor.getFirstNativeHeader("authorization");
        }
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            throw new AccessDeniedException("Missing Authorization Bearer JWT header on STOMP CONNECT");
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        try {
            JwtService.JwtClaims claims = jwtService.parseAndValidate(token);
            Authentication authentication = jwtService.toAuthentication(claims);
            accessor.setUser(authentication);
            log.info("Authenticated WebSocket STOMP session for user '{}' (role={})", claims.username(), claims.role());
        } catch (IllegalArgumentException ex) {
            throw new AccessDeniedException("Invalid or expired JWT token: " + ex.getMessage(), ex);
        }
    }

    private void authorizeSend(StompHeaderAccessor accessor) {
        Authentication authentication = requireAuthenticated(accessor);
        String destination = accessor.getDestination();
        if (destination == null) {
            return;
        }

        // Only admin can push notifications (either directly to /topic/notification or via /app/notification)
        if (destination.equals("/topic/notification")
                || destination.startsWith("/topic/notification/")
                || destination.equals("/app/notification")
                || destination.startsWith("/app/notification/")) {
            if (!hasRole(authentication, "ROLE_ADMIN")) {
                log.warn("Blocked notification push to {} by user '{}'", destination, authentication.getName());
                throw new AccessDeniedException("Forbidden: only admin can push notifications");
            }
        }

        // Only admin can execute instance administrative procedures like resetStatistics
        if (destination.equals("/app/instance/resetStatistics")) {
            if (!hasRole(authentication, "ROLE_ADMIN")) {
                log.warn("Blocked {} by user '{}'", destination, authentication.getName());
                throw new AccessDeniedException("Forbidden: only admin can execute resetStatistics");
            }
        }
    }

    private Authentication requireAuthenticated(StompHeaderAccessor accessor) {
        if (accessor.getUser() instanceof Authentication authentication && authentication.isAuthenticated()) {
            return authentication;
        }
        throw new AccessDeniedException("Authentication required");
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> role.equals(authority.getAuthority()));
    }
}
