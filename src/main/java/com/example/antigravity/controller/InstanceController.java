package com.example.antigravity.controller;

import com.example.antigravity.service.StatsRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Controller
public class InstanceController {

    private static final Logger log = LoggerFactory.getLogger(InstanceController.class);

    private final StatsRegistry statsRegistry;

    public InstanceController(StatsRegistry statsRegistry) {
        this.statsRegistry = statsRegistry;
    }

    /**
     * Handles WebSocket messages sent to /app/instance/resetStatistics and returns a boolean reply
     * to /user/queue/instance/resetStatistics (alternating: true on first call, false on next).
     * Restricted to users with role 'admin'.
     */
    @MessageMapping("/instance/resetStatistics")
    @SendToUser(destinations = "/queue/instance/resetStatistics", broadcast = false)
    public boolean resetStatistics(Principal principal) {
        if (!(principal instanceof Authentication auth)
                || auth.getAuthorities().stream().noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
            throw new AccessDeniedException("Forbidden: only admin can execute resetStatistics");
        }
        boolean result = statsRegistry.resetStatistics();
        log.info("Handled /app/instance/resetStatistics for '{}' -> {}", principal.getName(), result);
        return result;
    }
}
