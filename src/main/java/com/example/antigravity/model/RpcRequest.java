package com.example.antigravity.model;

import java.util.Map;

public record RpcRequest(
        String jsonrpc,
        String id,
        String method,
        Map<String, Object> params
) {
}
