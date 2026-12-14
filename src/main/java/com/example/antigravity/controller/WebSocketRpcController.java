package com.example.antigravity.controller;

import com.example.antigravity.model.RpcRequest;
import com.example.antigravity.model.RpcResponse;
import com.example.antigravity.service.RpcDispatcherService;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Controller
public class WebSocketRpcController {

    private final RpcDispatcherService rpcDispatcherService;

    public WebSocketRpcController(RpcDispatcherService rpcDispatcherService) {
        this.rpcDispatcherService = rpcDispatcherService;
    }

    /**
     * JSON-RPC 2.0 over STOMP WebSocket.
     * Clients subscribe to /user/queue/rpc-reply and send requests to /app/rpc.
     * Role authorization: admin can execute all methods; user can execute only 'echo'.
     */
    @MessageMapping("/rpc")
    @SendToUser(destinations = "/queue/rpc-reply", broadcast = false)
    public RpcResponse handleRpc(@Payload RpcRequest request, Principal principal) {
        Authentication authentication = principal instanceof Authentication auth ? auth : null;
        return rpcDispatcherService.dispatch(request, authentication);
    }
}
