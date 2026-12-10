package com.example.antigravity.model;

public record TopicMessage(
        String id,
        String sender,
        String content,
        String timestamp
) {
}
