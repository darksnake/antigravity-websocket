package com.example.antigravity;

import com.example.antigravity.model.LoginRequest;
import com.example.antigravity.model.LoginResponse;
import com.example.antigravity.model.NotificationMessage;
import com.example.antigravity.model.PushNotificationRequest;
import com.example.antigravity.model.RpcRequest;
import com.example.antigravity.model.RpcResponse;
import com.example.antigravity.model.TopicMessage;
import com.example.antigravity.service.NotificationScheduler;
import com.example.antigravity.service.RpcDispatcherService;
import com.example.antigravity.service.StatsRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WebSocketIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private NotificationScheduler notificationScheduler;

    @Autowired
    private StatsRegistry statsRegistry;

    private RestClient restClient;
    private WebSocketStompClient stompClient;
    private final List<StompSession> openSessions = new ArrayList<>();

    @BeforeEach
    void setUp() {
        restClient = RestClient.create("http://localhost:" + port);
        stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new JacksonJsonMessageConverter());
    }

    @AfterEach
    void tearDown() {
        for (StompSession session : openSessions) {
            if (session != null && session.isConnected()) {
                session.disconnect();
            }
        }
        openSessions.clear();
        if (stompClient != null) {
            stompClient.stop();
        }
    }

    private LoginResponse login(String username, String password) {
        return restClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new LoginRequest(username, password))
                .retrieve()
                .body(LoginResponse.class);
    }

    private StompSession connectWithToken(String jwtToken, CompletableFuture<Throwable> errorFuture) throws Exception {
        StompHeaders connectHeaders = new StompHeaders();
        if (jwtToken != null) {
            connectHeaders.add("Authorization", "Bearer " + jwtToken);
        }

        StompSession session = stompClient.connectAsync(
                        "ws://localhost:" + port + "/ws",
                        new WebSocketHttpHeaders(),
                        connectHeaders,
                        new StompSessionHandlerAdapter() {
                            @Override
                            public void handleException(
                                    StompSession s,
                                    StompCommand command,
                                    StompHeaders headers,
                                    byte[] payload,
                                    Throwable exception
                            ) {
                                if (errorFuture != null) {
                                    errorFuture.complete(exception);
                                }
                            }

                            @Override
                            public void handleTransportError(StompSession s, Throwable exception) {
                                if (errorFuture != null) {
                                    errorFuture.complete(exception);
                                }
                            }
                        }
                )
                .get(5, TimeUnit.SECONDS);

        openSessions.add(session);
        return session;
    }

    @Test
    void shouldAuthenticateUsersFromPropertiesAndRejectInvalidCredentials() {
        LoginResponse adminLogin = login("admin", "admin");
        assertThat(adminLogin).isNotNull();
        assertThat(adminLogin.token()).isNotBlank();
        assertThat(adminLogin.username()).isEqualTo("admin");
        assertThat(adminLogin.role()).isEqualTo("admin");

        LoginResponse userLogin = login("user", "user");
        assertThat(userLogin).isNotNull();
        assertThat(userLogin.token()).isNotBlank();
        assertThat(userLogin.username()).isEqualTo("user");
        assertThat(userLogin.role()).isEqualTo("user");

        assertThatThrownBy(() -> login("user", "wrong-password"))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);
    }

    @Test
    void shouldRejectUnauthenticatedWebSocketConnection() {
        assertThatThrownBy(() -> connectWithToken(null, null))
                .isInstanceOf(Exception.class);
    }

    @Test
    void shouldSendAndReceiveMessagesOnTopicChannel() throws Exception {
        String token = login("user", "user").token();
        StompSession session = connectWithToken(token, null);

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

        Thread.sleep(150);
        session.send("/app/messages", new TopicMessage(null, "Alice", "Hello WebSocket Topic!", null));

        TopicMessage message = received.get(5, TimeUnit.SECONDS);
        assertThat(message.id()).isNotBlank();
        assertThat(message.sender()).isEqualTo("Alice");
        assertThat(message.content()).isEqualTo("Hello WebSocket Topic!");
        assertThat(message.timestamp()).isNotBlank();
    }

    @Test
    void shouldAllowAdminToExecuteAllRpcMethodsAndRestrictUserToEchoOnly() throws Exception {
        // Admin can execute calculate & echo
        StompSession adminSession = connectWithToken(login("admin", "admin").token(), null);
        BlockingQueue<RpcResponse> adminReplies = new LinkedBlockingQueue<>();
        adminSession.subscribe("/user/queue/rpc-reply", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return RpcResponse.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                adminReplies.add((RpcResponse) payload);
            }
        });

        // User can execute ONLY echo
        StompSession userSession = connectWithToken(login("user", "user").token(), null);
        BlockingQueue<RpcResponse> userReplies = new LinkedBlockingQueue<>();
        userSession.subscribe("/user/queue/rpc-reply", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return RpcResponse.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                userReplies.add((RpcResponse) payload);
            }
        });

        Thread.sleep(150);

        // 1. Admin invokes calculate -> succeeds
        adminSession.send("/app/rpc", new RpcRequest(
                "2.0",
                "admin-calc-1",
                "calculate",
                Map.of("operation", "multiply", "a", 6, "b", 7)
        ));
        RpcResponse adminCalc = adminReplies.poll(5, TimeUnit.SECONDS);
        assertThat(adminCalc).isNotNull();
        assertThat(adminCalc.id()).isEqualTo("admin-calc-1");
        assertThat(adminCalc.error()).isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> calcResult = (Map<String, Object>) adminCalc.result();
        assertThat(((Number) calcResult.get("value")).doubleValue()).isEqualTo(42.0);

        // 2. User invokes echo -> succeeds
        userSession.send("/app/rpc", new RpcRequest(
                "2.0",
                "user-echo-1",
                "echo",
                Map.of("text", "hello")
        ));
        RpcResponse userEcho = userReplies.poll(5, TimeUnit.SECONDS);
        assertThat(userEcho).isNotNull();
        assertThat(userEcho.id()).isEqualTo("user-echo-1");
        assertThat(userEcho.error()).isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> echoResult = (Map<String, Object>) userEcho.result();
        assertThat(echoResult.get("uppercase")).isEqualTo("HELLO");

        // 3. User invokes calculate -> Forbidden (-32003)
        userSession.send("/app/rpc", new RpcRequest(
                "2.0",
                "user-calc-denied",
                "calculate",
                Map.of("operation", "add", "a", 1, "b", 2)
        ));
        RpcResponse userCalc = userReplies.poll(5, TimeUnit.SECONDS);
        assertThat(userCalc).isNotNull();
        assertThat(userCalc.id()).isEqualTo("user-calc-denied");
        assertThat(userCalc.result()).isNull();
        assertThat(userCalc.error()).isNotNull();
        assertThat(userCalc.error().code()).isEqualTo(RpcDispatcherService.ERROR_FORBIDDEN);

        // 4. User invokes triggerNotification -> Forbidden (-32003)
        userSession.send("/app/rpc", new RpcRequest(
                "2.0",
                "user-notif-denied",
                "triggerNotification",
                Map.of()
        ));
        RpcResponse userTriggerNotif = userReplies.poll(5, TimeUnit.SECONDS);
        assertThat(userTriggerNotif).isNotNull();
        assertThat(userTriggerNotif.error()).isNotNull();
        assertThat(userTriggerNotif.error().code()).isEqualTo(RpcDispatcherService.ERROR_FORBIDDEN);
    }

    @Test
    void shouldAllowUserToReadNotificationsWhileOnlyAdminCanPushNotifications() throws Exception {
        String adminToken = login("admin", "admin").token();
        String userToken = login("user", "user").token();

        CompletableFuture<Throwable> userError = new CompletableFuture<>();
        StompSession adminSession = connectWithToken(adminToken, null);
        StompSession userSession = connectWithToken(userToken, userError);

        BlockingQueue<NotificationMessage> userNotifications = new LinkedBlockingQueue<>();
        userSession.subscribe("/topic/notification", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return NotificationMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                userNotifications.add((NotificationMessage) payload);
            }
        });

        Thread.sleep(150);

        // 1. Scheduled notification is readable by 'user'
        notificationScheduler.publishScheduledTimeNotification();
        NotificationMessage scheduled = userNotifications.poll(5, TimeUnit.SECONDS);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.title()).isEqualTo("Server Time Alert");
        assertThat(scheduled.source()).isEqualTo("scheduler");

        // 2. Admin can push notification via WebSocket /app/notification and 'user' reads it
        adminSession.send("/app/notification", new PushNotificationRequest("Admin Notice", "System maintenance at 22:00"));
        NotificationMessage pushed = userNotifications.poll(5, TimeUnit.SECONDS);
        assertThat(pushed).isNotNull();
        assertThat(pushed.title()).isEqualTo("Admin Notice");
        assertThat(pushed.message()).isEqualTo("System maintenance at 22:00");
        assertThat(pushed.source()).isEqualTo("admin");

        // 3. Admin can push notification via REST POST /api/notifications/push
        ResponseEntity<NotificationMessage> adminRestPush = restClient.post()
                .uri("/api/notifications/push")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new PushNotificationRequest("REST Notice", "Pushed over HTTP"))
                .retrieve()
                .toEntity(NotificationMessage.class);
        assertThat(adminRestPush.getStatusCode()).isEqualTo(HttpStatus.OK);
        NotificationMessage restReceived = userNotifications.poll(5, TimeUnit.SECONDS);
        assertThat(restReceived).isNotNull();
        assertThat(restReceived.message()).isEqualTo("Pushed over HTTP");

        // 4. User CANNOT push notification via REST -> 403 Forbidden
        assertThatThrownBy(() -> restClient.post()
                .uri("/api/notifications/push")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new PushNotificationRequest("Blocked", "Should fail"))
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.Forbidden.class);

        // 5. User CANNOT push notification via WebSocket /app/notification -> STOMP error / blocked
        userSession.send("/app/notification", new PushNotificationRequest("Blocked WS", "Should fail"));
        Throwable wsFailure = userError.get(5, TimeUnit.SECONDS);
        assertThat(wsFailure).isNotNull();
        assertThat(userNotifications.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void shouldAlternateBooleanResponseForResetStatisticsForAdmin() throws Exception {
        StompSession adminSession = connectWithToken(login("admin", "admin").token(), null);
        BlockingQueue<Boolean> replies = new LinkedBlockingQueue<>();

        adminSession.subscribe("/user/queue/instance/resetStatistics", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Boolean.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                replies.add((Boolean) payload);
            }
        });

        Thread.sleep(150);
        statsRegistry.incrementTopicMessages();
        assertThat(statsRegistry.getTopicMessagesCount()).isGreaterThan(0);

        // First call: returns true and resets statistics
        adminSession.send("/app/instance/resetStatistics", "");
        Boolean firstResult = replies.poll(5, TimeUnit.SECONDS);
        assertThat(firstResult).isTrue();
        assertThat(statsRegistry.getTopicMessagesCount()).isZero();

        // Second call: returns false
        adminSession.send("/app/instance/resetStatistics", "");
        Boolean secondResult = replies.poll(5, TimeUnit.SECONDS);
        assertThat(secondResult).isFalse();

        // Third call: alternates back to true
        adminSession.send("/app/instance/resetStatistics", "");
        Boolean thirdResult = replies.poll(5, TimeUnit.SECONDS);
        assertThat(thirdResult).isTrue();
    }
}
