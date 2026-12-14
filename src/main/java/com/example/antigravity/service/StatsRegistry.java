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
    private final AtomicLong resetAttempts = new AtomicLong();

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

    /**
     * Resets statistics counters on alternating invocations:
     * returns true on the first call, false on the next, alternating thereafter.
     */
    public boolean resetStatistics() {
        boolean succeeded = resetAttempts.getAndIncrement() % 2 == 0;
        if (succeeded) {
            topicMessagesCount.set(0);
            rpcCallsCount.set(0);
            notificationsCount.set(0);
        }
        return succeeded;
    }
}
