package com.example.antigravity.service;

import com.example.antigravity.model.NotificationMessage;
import com.example.antigravity.model.RpcRequest;
import com.example.antigravity.model.RpcResponse;
import org.springframework.boot.SpringBootVersion;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class RpcDispatcherService {

    private static final int ERROR_INVALID_REQUEST = -32600;
    private static final int ERROR_METHOD_NOT_FOUND = -32601;
    private static final int ERROR_INVALID_PARAMS = -32602;
    public static final int ERROR_FORBIDDEN = -32003;

    private final StatsRegistry statsRegistry;
    private final NotificationScheduler notificationScheduler;

    public RpcDispatcherService(StatsRegistry statsRegistry, NotificationScheduler notificationScheduler) {
        this.statsRegistry = statsRegistry;
        this.notificationScheduler = notificationScheduler;
    }

    public RpcResponse dispatch(RpcRequest request, Authentication authentication) {
        if (request == null || request.method() == null || request.method().isBlank()) {
            return RpcResponse.failure(request != null ? request.id() : null, ERROR_INVALID_REQUEST, "RPC method must not be blank");
        }

        boolean isAdmin = isAdmin(authentication);
        if (!isAdmin && !"echo".equals(request.method())) {
            return RpcResponse.failure(
                    request.id(),
                    ERROR_FORBIDDEN,
                    "Forbidden: only role 'admin' can execute RPC method '" + request.method()
                            + "'. Role 'user' is only permitted to execute 'echo'."
            );
        }

        statsRegistry.incrementRpcCalls();
        Map<String, Object> params = request.params() != null ? request.params() : Map.of();

        return switch (request.method()) {
            case "getServerTime" -> handleGetServerTime(request.id());
            case "calculate" -> handleCalculate(request.id(), params);
            case "echo" -> handleEcho(request.id(), params);
            case "getStats" -> handleGetStats(request.id());
            case "triggerNotification" -> handleTriggerNotification(request.id());
            default -> RpcResponse.failure(
                    request.id(),
                    ERROR_METHOD_NOT_FOUND,
                    "Unknown RPC method: " + request.method()
            );
        };
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    private RpcResponse handleGetServerTime(String id) {
        ZonedDateTime now = ZonedDateTime.now();
        long uptimeSeconds = Duration.between(statsRegistry.getStartedAt(), Instant.now()).toSeconds();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("isoTimestamp", now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        result.put("formatted", now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")));
        result.put("zone", now.getZone().getId());
        result.put("epochMillis", now.toInstant().toEpochMilli());
        result.put("uptimeSeconds", uptimeSeconds);
        return RpcResponse.success(id, result);
    }

    private RpcResponse handleCalculate(String id, Map<String, Object> params) {
        String operation = params.getOrDefault("operation", "add").toString().toLowerCase();
        Double a = toDouble(params.get("a"));
        Double b = toDouble(params.get("b"));

        if (a == null || b == null) {
            return RpcResponse.failure(id, ERROR_INVALID_PARAMS, "Parameters 'a' and 'b' must be valid numbers");
        }

        double computed;
        switch (operation) {
            case "add" -> computed = a + b;
            case "subtract" -> computed = a - b;
            case "multiply" -> computed = a * b;
            case "divide" -> {
                if (b == 0.0) {
                    return RpcResponse.failure(id, ERROR_INVALID_PARAMS, "Division by zero is not allowed");
                }
                computed = a / b;
            }
            default -> {
                return RpcResponse.failure(
                        id,
                        ERROR_INVALID_PARAMS,
                        "Unsupported operation '" + operation + "'. Use add, subtract, multiply, or divide"
                );
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("operation", operation);
        result.put("a", a);
        result.put("b", b);
        result.put("value", computed);
        return RpcResponse.success(id, result);
    }

    private RpcResponse handleEcho(String id, Map<String, Object> params) {
        String text = params.getOrDefault("text", "").toString();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("original", text);
        result.put("uppercase", text.toUpperCase());
        result.put("reversed", new StringBuilder(text).reverse().toString());
        result.put("length", text.length());
        return RpcResponse.success(id, result);
    }

    private RpcResponse handleGetStats(String id) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("javaVersion", System.getProperty("java.version"));
        result.put("springBootVersion", SpringBootVersion.getVersion());
        result.put("topicMessages", statsRegistry.getTopicMessagesCount());
        result.put("rpcCalls", statsRegistry.getRpcCallsCount());
        result.put("notificationsPublished", statsRegistry.getNotificationsCount());
        result.put("startedAt", statsRegistry.getStartedAt().toString());
        return RpcResponse.success(id, result);
    }

    private RpcResponse handleTriggerNotification(String id) {
        NotificationMessage published = notificationScheduler.publishCurrentTimeNotification("rpc");
        return RpcResponse.success(id, published);
    }

    private Double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String str && !str.isBlank()) {
            try {
                return Double.parseDouble(str.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
