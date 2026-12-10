package com.example.antigravity.controller;

import com.example.antigravity.model.TopicMessage;
import com.example.antigravity.service.StatsRegistry;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.stereotype.Controller;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Controller
public class TopicMessageController {

    private final StatsRegistry statsRegistry;

    public TopicMessageController(StatsRegistry statsRegistry) {
        this.statsRegistry = statsRegistry;
    }

    /**
     * Receives messages sent to /app/messages and broadcasts them to all subscribers on /topic/messages.
     */
    @MessageMapping("/messages")
    @SendTo("/topic/messages")
    public TopicMessage broadcastMessage(@Payload TopicMessage incoming) {
        statsRegistry.incrementTopicMessages();
        String sender = (incoming.sender() == null || incoming.sender().isBlank())
                ? "Anonymous"
                : incoming.sender().trim();
        String content = incoming.content() == null ? "" : incoming.content().trim();

        return new TopicMessage(
                UUID.randomUUID().toString(),
                sender,
                content,
                ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        );
    }
}
