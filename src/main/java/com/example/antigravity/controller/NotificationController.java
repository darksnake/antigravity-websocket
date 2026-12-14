package com.example.antigravity.controller;

import com.example.antigravity.model.NotificationMessage;
import com.example.antigravity.model.PushNotificationRequest;
import com.example.antigravity.service.NotificationScheduler;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
public class NotificationController {

    private final NotificationScheduler notificationScheduler;

    public NotificationController(NotificationScheduler notificationScheduler) {
        this.notificationScheduler = notificationScheduler;
    }

    /**
     * WebSocket endpoint (/app/notification) for pushing notifications to /topic/notification.
     * Restricted to users with role 'admin'.
     */
    @MessageMapping("/notification")
    public void pushViaWebSocket(@Payload PushNotificationRequest request, Principal principal) {
        requireAdmin(principal);
        String title = request != null ? request.title() : null;
        String message = request != null ? request.message() : null;
        notificationScheduler.publishCustomNotification(title, message, principal.getName());
    }

    /**
     * REST endpoint (POST /api/notifications/push) for pushing notifications to /topic/notification.
     * Protected by SecurityConfig (ROLE_ADMIN required).
     */
    @PostMapping("/api/notifications/push")
    public ResponseEntity<NotificationMessage> pushViaRest(
            @RequestBody(required = false) PushNotificationRequest request,
            Authentication authentication
    ) {
        String title = request != null ? request.title() : null;
        String message = request != null ? request.message() : null;
        NotificationMessage published = notificationScheduler.publishCustomNotification(
                title,
                message,
                authentication.getName()
        );
        return ResponseEntity.ok(published);
    }

    private void requireAdmin(Principal principal) {
        if (principal instanceof Authentication auth
                && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
            return;
        }
        throw new AccessDeniedException("Forbidden: only admin can push notifications");
    }
}
