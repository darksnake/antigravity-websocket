package com.example.antigravity.model;

public record NotificationMessage(
        String id,
        String title,
        String message,
        String serverTime,
        String isoTimestamp,
        String source
) {
}
