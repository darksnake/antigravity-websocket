# Antigravity — Java 21 + Spring Boot 4.0.5 + Angular Material WebSocket & RPC Example

An end-to-end unified Java Maven project demonstrating:

- **Java 21** + **Spring Boot 4.0.5** (`spring-boot-starter-webmvc`, `spring-boot-starter-websocket`)
- **Angular 19** + **Angular Material** (`@angular/material`, `@stomp/stompjs`) residing in `src/main/webapp` and bundled into Spring Boot's static resources via Maven
- **WebSocket `/topic` Pub/Sub Messaging**: send messages to `/app/messages` and receive broadcasts on `/topic/messages`
- **WebSocket JSON-RPC 2.0**: request/reply over STOMP (`/app/rpc` ↔ `/user/queue/rpc-reply`) with request `id` correlation, typed error responses, and latency measurement
- **Scheduled 5-Minute Alert Notifications**: backend `@Scheduled` job publishes the current server time every 5 minutes to `/topic/notification`, displayed in Angular Material as an alert snackbar + dismissible alert banner + history log

---

## Project Structure

```text
C:\Projects\Java\Antigravity\
├── pom.xml                                      # Unified Maven build (Spring Boot + Angular via exec-maven-plugin)
├── README.md
└── src/
    ├── main/
    │   ├── java/com/example/antigravity/
    │   │   ├── AntigravityApplication.java
    │   │   ├── config/WebSocketConfig.java
    │   │   ├── controller/TopicMessageController.java
    │   │   ├── controller/WebSocketRpcController.java
    │   │   ├── model/
    │   │   └── service/
    │   │       ├── NotificationScheduler.java
    │   │       ├── RpcDispatcherService.java
    │   │       └── StatsRegistry.java
    │   ├── resources/
    │   │   └── application.yml
    │   └── webapp/                              # Angular 19 + Angular Material frontend
    │       ├── package.json
    │       ├── angular.json
    │       ├── proxy.conf.json
    │       ├── tsconfig.json
    │       ├── tsconfig.app.json
    │       └── src/app/
    │           ├── models/websocket.models.ts
    │           ├── services/websocket.service.ts
    │           └── app.component.{ts,html,scss}
    └── test/
        └── java/com/example/antigravity/
            └── WebSocketIntegrationTest.java
```

---

## WebSocket Endpoints & Destinations

| Purpose | Client Sends To | Client Subscribes To |
| --- | --- | --- |
| STOMP Endpoint | `ws://localhost:8080/ws` | — |
| Topic Messaging | `/app/messages` | `/topic/messages` |
| JSON-RPC 2.0 over WebSocket | `/app/rpc` | `/user/queue/rpc-reply` |
| 5-Minute Time Alert Notifications | *(backend `@Scheduled` every 5 min)* | `/topic/notification` |

### Supported JSON-RPC 2.0 Methods (`/app/rpc`)

- `getServerTime`: Returns current server time, ISO timestamp, timezone, and JVM uptime.
- `calculate`: Performs arithmetic (`operation`: `add` | `subtract` | `multiply` | `divide`, `a`, `b`); returns a JSON-RPC `-32602` error on division by zero.
- `echo`: Returns the original text, uppercase, reversed string, and length.
- `getStats`: Returns Java version, Spring Boot version, and message/RPC/notification counts.
- `triggerNotification`: Immediately publishes a current-time alert on `/topic/notification` (handy for testing alerts without waiting 5 minutes).

---

## How to Build & Run

### 1. Run Unified Application (Backend + Angular Frontend on Port 8080)

```powershell
cd C:\Projects\Java\Antigravity
mvn spring-boot:run
```

Maven automatically runs `npm install` and `npm run build` inside `src/main/webapp` (using your local Node.js / npm installation), copies the production bundle into `target/classes/static`, and starts Spring Boot.

Open **http://localhost:8080** in your browser.

### 2. Package as a Single Executable JAR

```powershell
mvn clean package
java -jar target\antigravity-websocket-1.0.0-SNAPSHOT.jar
```

### 3. Run Tests

```powershell
# Full build + tests (including Angular build)
mvn test

# Fast Java-only tests (skip Angular build)
mvn test -Dskip.frontend=true
```

> The 5-minute notification interval is configured in `src/main/resources/application.yml` (`app.notification.interval-ms: 300000`).

### 4. Optional: Angular Live-Reload Dev Server (Port 4200)

For rapid UI iteration with hot reload while the Spring Boot backend runs on port `8080`:

```powershell
# Terminal 1 (backend without rebuilding frontend)
mvn spring-boot:run -Dskip.frontend=true

# Terminal 2 (Angular dev server with WebSocket proxy)
cd src\main\webapp
npm install
npm start
```

Open **http://localhost:4200** in your browser.

---

## Testing the Features

1. **Topic Messaging (`/topic/messages`)**: Open two browser tabs at `http://localhost:8080`, send a message in one tab, and see it appear immediately in both tabs.
2. **WebSocket JSON-RPC (`/app/rpc` ↔ `/user/queue/rpc-reply`)**: Choose any RPC method (`getServerTime`, `calculate`, `echo`, `getStats`, `triggerNotification`) and click **Invoke RPC** to see the correlated JSON-RPC 2.0 response and latency in ms. Try dividing by `0` in `calculate` to observe structured JSON-RPC error handling.
3. **5-Minute Alert Notifications (`/topic/notification`)**: Every 5 minutes the backend publishes the current server time on `/topic/notification`, triggering a Material SnackBar alert and an alert banner at the top of the page. Click **Trigger Alert Now (via RPC)** to test the alert immediately.
