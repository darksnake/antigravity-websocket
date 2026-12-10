package com.example.antigravity.controller;

import com.example.antigravity.model.RpcRequest;
import com.example.antigravity.model.RpcResponse;
import com.example.antigravity.service.RpcDispatcherService;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;

@Controller
public class WebSocketRpcController {

    private final RpcDispatcherService rpcDispatcherService;

    public WebSocketRpcController(RpcDispatcherService rpcDispatcherService) {
        this.rpcDispatcherService = rpcDispatcherService;
    }

    /**
     * JSON-RPC 2.0 over STOMP WebSocket.
     * Clients subscribe to /user/queue/rpc-reply and send requests to /app/rpc.
     * The response is routed exclusively back to the calling WebSocket session.
     */
    @MessageMapping("/rpc")
    @SendToUser("/queue/rpc-reply")
    public RpcResponse handleRpc(@Payload RpcRequest request) {
        return rpcDispatcherService.dispatch(request);
    }
}
