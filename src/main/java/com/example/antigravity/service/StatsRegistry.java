package com.example.antigravity.service;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class StatsRegistry {

    private final Instant startedAt = Instant.now();
    private final AtomicLong topicMessagesCount = new AtomicLong();
    private final AtomicLong rpcCallsCount = new AtomicLong();
    private final AtomicLong notificationsCount = new AtomicLong();

    public long incrementTopicMessages() {
        return topicMessagesCount.incrementAndGet();
    }

    public long incrementRpcCalls() {
        return rpcCallsCount.incrementAndGet();
    }

    public long incrementNotifications() {
        return notificationsCount.incrementAndGet();
    }

    public long getTopicMessagesCount() {
        return topicMessagesCount.get();
    }

    public long getRpcCallsCount() {
        return rpcCallsCount.get();
    }

    public long getNotificationsCount() {
        return notificationsCount.get();
    }

    public Instant getStartedAt() {
        return startedAt;
    }
}
