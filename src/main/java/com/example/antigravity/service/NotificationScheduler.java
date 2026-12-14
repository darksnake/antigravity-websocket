package com.example.antigravity.service;

import com.example.antigravity.model.NotificationMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Service
public class NotificationScheduler {

    public static final String NOTIFICATION_TOPIC = "/topic/notification";

    private static final Logger log = LoggerFactory.getLogger(NotificationScheduler.class);
    private static final DateTimeFormatter DISPLAY_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z");

    private final SimpMessagingTemplate messagingTemplate;
    private final StatsRegistry statsRegistry;

    public NotificationScheduler(SimpMessagingTemplate messagingTemplate, StatsRegistry statsRegistry) {
        this.messagingTemplate = messagingTemplate;
        this.statsRegistry = statsRegistry;
    }

    /**
     * Publishes the current server time on /topic/notification every 5 minutes (300,000 ms).
     */
    @Scheduled(fixedRateString = "${app.notification.interval-ms:300000}")
    public void publishScheduledTimeNotification() {
        publishCurrentTimeNotification("scheduler");
    }

    public NotificationMessage publishCurrentTimeNotification(String source) {
        ZonedDateTime now = ZonedDateTime.now();
        String formattedTime = now.format(DISPLAY_TIME_FORMAT);
        String isoTime = now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);

        NotificationMessage notification = new NotificationMessage(
                UUID.randomUUID().toString(),
                "Server Time Alert",
                "Current server time is " + formattedTime,
                formattedTime,
                isoTime,
                source
        );

        statsRegistry.incrementNotifications();
        messagingTemplate.convertAndSend(NOTIFICATION_TOPIC, notification);
        log.info("Published notification [{}] to {}: {}", source, NOTIFICATION_TOPIC, formattedTime);
        return notification;
    }

    public NotificationMessage publishCustomNotification(String title, String message, String source) {
        ZonedDateTime now = ZonedDateTime.now();
        String formattedTime = now.format(DISPLAY_TIME_FORMAT);
        String isoTime = now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);

        String resolvedTitle = (title == null || title.isBlank()) ? "Admin Notification" : title.trim();
        String resolvedMessage = (message == null || message.isBlank())
                ? "Notification pushed at " + formattedTime
                : message.trim();

        NotificationMessage notification = new NotificationMessage(
                UUID.randomUUID().toString(),
                resolvedTitle,
                resolvedMessage,
                formattedTime,
                isoTime,
                source
        );

        statsRegistry.incrementNotifications();
        messagingTemplate.convertAndSend(NOTIFICATION_TOPIC, notification);
        log.info("Published custom notification [{}] to {}: {}", source, NOTIFICATION_TOPIC, resolvedMessage);
        return notification;
    }
}
