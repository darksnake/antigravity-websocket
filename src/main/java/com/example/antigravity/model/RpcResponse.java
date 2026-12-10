package com.example.antigravity.model;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

public record RpcResponse(
        String jsonrpc,
        String id,
        Object result,
        RpcError error,
        String executedAt
) {

    public static RpcResponse success(String id, Object result) {
        return new RpcResponse(
                "2.0",
                id,
                result,
                null,
                ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        );
    }

    public static RpcResponse failure(String id, int code, String message) {
        return new RpcResponse(
                "2.0",
                id,
                null,
                new RpcError(code, message),
                ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        );
    }
}
