package com.example.antigravity;

import com.example.antigravity.model.NotificationMessage;
import com.example.antigravity.model.RpcRequest;
import com.example.antigravity.model.RpcResponse;
import com.example.antigravity.model.TopicMessage;
import com.example.antigravity.service.NotificationScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WebSocketIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private NotificationScheduler notificationScheduler;

    private WebSocketStompClient stompClient;
    private StompSession session;

    @BeforeEach
    void setUp() throws Exception {
        stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new JacksonJsonMessageConverter());

        String url = "ws://localhost:" + port + "/ws";
        session = stompClient.connectAsync(url, new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS);
    }

    @AfterEach
    void tearDown() {
        if (session != null && session.isConnected()) {
            session.disconnect();
        }
        if (stompClient != null) {
            stompClient.stop();
        }
    }

    @Test
    void shouldSendAndReceiveMessagesOnTopicChannel() throws Exception {
        CompletableFuture<TopicMessage> received = new CompletableFuture<>();

        session.subscribe("/topic/messages", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return TopicMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.complete((TopicMessage) payload);
            }
        });

        session.send("/app/messages", new TopicMessage(null, "Alice", "Hello WebSocket Topic!", null));

        TopicMessage message = received.get(5, TimeUnit.SECONDS);
        assertThat(message.id()).isNotBlank();
        assertThat(message.sender()).isEqualTo("Alice");
        assertThat(message.content()).isEqualTo("Hello WebSocket Topic!");
        assertThat(message.timestamp()).isNotBlank();
    }

    @Test
    void shouldHandleJsonRpcOverWebSocket() throws Exception {
        CompletableFuture<RpcResponse> received = new CompletableFuture<>();

        session.subscribe("/user/queue/rpc-reply", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return RpcResponse.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.complete((RpcResponse) payload);
            }
        });

        // Allow subscription frame to register with the broker
        Thread.sleep(150);

        RpcRequest request = new RpcRequest(
                "2.0",
                "rpc-calc-1",
                "calculate",
                Map.of("operation", "multiply", "a", 6, "b", 7)
        );
        session.send("/app/rpc", request);

        RpcResponse response = received.get(5, TimeUnit.SECONDS);
        assertThat(response.jsonrpc()).isEqualTo("2.0");
        assertThat(response.id()).isEqualTo("rpc-calc-1");
        assertThat(response.error()).isNull();
        assertThat(response.result()).isInstanceOf(Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) response.result();
        assertThat(((Number) result.get("value")).doubleValue()).isEqualTo(42.0);
    }

    @Test
    void shouldPublishNotificationWithCurrentTimeToTopicNotification() throws Exception {
        CompletableFuture<NotificationMessage> received = new CompletableFuture<>();

        session.subscribe("/topic/notification", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return NotificationMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.complete((NotificationMessage) payload);
            }
        });

        Thread.sleep(150);
        notificationScheduler.publishScheduledTimeNotification();

        NotificationMessage notification = received.get(5, TimeUnit.SECONDS);
        assertThat(notification.id()).isNotBlank();
        assertThat(notification.title()).isEqualTo("Server Time Alert");
        assertThat(notification.serverTime()).isNotBlank();
        assertThat(notification.message()).contains("Current server time is");
        assertThat(notification.source()).isEqualTo("scheduler");
    }
}
