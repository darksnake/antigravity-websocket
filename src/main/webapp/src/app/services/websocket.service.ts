import { Injectable, NgZone, OnDestroy } from '@angular/core';
import { Client, IMessage, StompSubscription } from '@stomp/stompjs';
import { BehaviorSubject, Observable, Subject } from 'rxjs';
import {
  ConnectionState,
  NotificationMessage,
  RpcRequest,
  RpcResponse,
  TopicMessage
} from '../models/websocket.models';

interface PendingRpc {
  resolve: (response: RpcResponse<any>) => void;
  reject: (reason: Error) => void;
  timeoutHandle: ReturnType<typeof setTimeout>;
}

interface PendingBooleanReply {
  resolve: (result: boolean) => void;
  reject: (reason: Error) => void;
  timeoutHandle: ReturnType<typeof setTimeout>;
}

@Injectable({
  providedIn: 'root'
})
export class WebSocketService implements OnDestroy {
  readonly brokerUrl: string;

  private client: Client | null = null;
  private subscriptions: StompSubscription[] = [];
  private readonly pendingRpcCalls = new Map<string, PendingRpc>();
  private readonly pendingResetStatistics: PendingBooleanReply[] = [];

  private readonly connectionStateSubject = new BehaviorSubject<ConnectionState>('disconnected');
  private readonly topicMessagesSubject = new Subject<TopicMessage>();
  private readonly notificationsSubject = new Subject<NotificationMessage>();
  private readonly stompErrorsSubject = new Subject<string>();

  readonly connectionState$: Observable<ConnectionState> = this.connectionStateSubject.asObservable();
  readonly topicMessages$: Observable<TopicMessage> = this.topicMessagesSubject.asObservable();
  readonly notifications$: Observable<NotificationMessage> = this.notificationsSubject.asObservable();
  readonly stompErrors$: Observable<string> = this.stompErrorsSubject.asObservable();

  constructor(private readonly ngZone: NgZone) {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    this.brokerUrl =
      window.location.port === '4200'
        ? 'ws://localhost:8080/ws'
        : `${protocol}//${window.location.host}/ws`;
  }

  connect(token: string): void {
    if (!token) {
      throw new Error('JWT token is required to connect to WebSocket');
    }
    if (this.client?.active) {
      return;
    }

    this.connectionStateSubject.next('connecting');

    this.client = new Client({
      brokerURL: this.brokerUrl,
      connectHeaders: {
        Authorization: `Bearer ${token}`
      },
      reconnectDelay: 5000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      onConnect: () => {
        this.ngZone.run(() => {
          this.connectionStateSubject.next('connected');
          this.subscribeChannels();
        });
      },
      onDisconnect: () => {
        this.ngZone.run(() => {
          this.connectionStateSubject.next('disconnected');
          this.rejectPendingRpcCalls('WebSocket disconnected');
        });
      },
      onWebSocketClose: () => {
        this.ngZone.run(() => {
          if (this.client?.active) {
            this.connectionStateSubject.next('connecting');
          } else {
            this.connectionStateSubject.next('disconnected');
          }
          this.rejectPendingRpcCalls('WebSocket connection closed');
        });
      },
      onStompError: (frame) => {
        this.ngZone.run(() => {
          const message = frame.headers['message'] || frame.body || 'STOMP authorization or protocol error';
          console.error('STOMP error:', message, frame.body);
          this.stompErrorsSubject.next(message);
        });
      }
    });

    this.client.activate();
  }

  disconnect(): void {
    this.clearSubscriptions();
    this.rejectPendingRpcCalls('Disconnected by user');
    if (this.client) {
      void this.client.deactivate();
      this.client = null;
    }
    this.connectionStateSubject.next('disconnected');
  }

  sendTopicMessage(sender: string, content: string): void {
    this.ensureConnected();
    const payload: TopicMessage = { sender, content };
    this.client!.publish({
      destination: '/app/messages',
      body: JSON.stringify(payload)
    });
  }

  pushNotification(title: string, message: string): void {
    this.ensureConnected();
    this.client!.publish({
      destination: '/app/notification',
      body: JSON.stringify({ title, message })
    });
  }

  callRpc<T = unknown>(
    method: string,
    params: Record<string, unknown> = {},
    timeoutMs = 10000
  ): Promise<RpcResponse<T>> {
    this.ensureConnected();

    const id = this.generateId();
    const request: RpcRequest = {
      jsonrpc: '2.0',
      id,
      method,
      params
    };

    return new Promise<RpcResponse<T>>((resolve, reject) => {
      const timeoutHandle = setTimeout(() => {
        this.pendingRpcCalls.delete(id);
        reject(new Error(`RPC call '${method}' timed out after ${timeoutMs} ms`));
      }, timeoutMs);

      this.pendingRpcCalls.set(id, { resolve, reject, timeoutHandle });

      this.client!.publish({
        destination: '/app/rpc',
        body: JSON.stringify(request)
      });
    });
  }

  resetStatistics(timeoutMs = 10000): Promise<boolean> {
    this.ensureConnected();

    return new Promise<boolean>((resolve, reject) => {
      const pending: PendingBooleanReply = {
        resolve,
        reject,
        timeoutHandle: setTimeout(() => {
          const index = this.pendingResetStatistics.indexOf(pending);
          if (index !== -1) {
            this.pendingResetStatistics.splice(index, 1);
          }
          reject(new Error(`Reset statistics timed out after ${timeoutMs} ms`));
        }, timeoutMs)
      };

      this.pendingResetStatistics.push(pending);

      this.client!.publish({
        destination: '/app/instance/resetStatistics',
        body: ''
      });
    });
  }

  ngOnDestroy(): void {
    this.disconnect();
  }

  private subscribeChannels(): void {
    this.clearSubscriptions();
    if (!this.client) {
      return;
    }

    // 1. Broadcast chat/messages topic
    this.subscribeChannel<TopicMessage>('/topic/messages', (message) =>
      this.topicMessagesSubject.next(message)
    );

    // 2. Scheduled 5-minute current-time alert notifications topic
    this.subscribeChannel<NotificationMessage>('/topic/notification', (notification) =>
      this.notificationsSubject.next(notification)
    );

    // 3. Per-session JSON-RPC reply queue
    this.subscribeChannel('/user/queue/rpc-reply', (response) =>
      this.handleRpcReply(response)
    );

    // 4. Per-session boolean reply queue for /app/instance/resetStatistics
    this.subscribeChannel<boolean>(
      '/user/queue/instance/resetStatistics',
      (result) => this.handleResetStatisticsReply(result),
      (body) => Boolean(JSON.parse(body))
    );
  }

  private subscribeChannel<T = RpcResponse>(
    destination: string,
    handler: (response: T) => void,
    parser: (body: string) => T = (body) => JSON.parse(body) as T
  ): void {
    if (!this.client) {
      return;
    }

    this.subscriptions.push(
      this.client.subscribe(destination, (frame: IMessage) => {
        const response = parser(frame.body);
        this.ngZone.run(() => handler(response));
      })
    );
  }

  private handleResetStatisticsReply(result: boolean): void {
    const pending = this.pendingResetStatistics.shift();
    if (!pending) {
      return;
    }
    clearTimeout(pending.timeoutHandle);
    pending.resolve(result);
  }

  private handleRpcReply(response: RpcResponse): void {
    const pending = this.pendingRpcCalls.get(response.id);
    if (!pending) {
      return;
    }
    clearTimeout(pending.timeoutHandle);
    this.pendingRpcCalls.delete(response.id);
    pending.resolve(response);
  }

  private clearSubscriptions(): void {
    for (const sub of this.subscriptions) {
      try {
        sub.unsubscribe();
      } catch {
        // Ignore unsubscribe errors during disconnect
      }
    }
    this.subscriptions = [];
  }

  private rejectPendingRpcCalls(reason: string): void {
    for (const [id, pending] of this.pendingRpcCalls.entries()) {
      clearTimeout(pending.timeoutHandle);
      pending.reject(new Error(reason));
      this.pendingRpcCalls.delete(id);
    }
    while (this.pendingResetStatistics.length > 0) {
      const pending = this.pendingResetStatistics.shift()!;
      clearTimeout(pending.timeoutHandle);
      pending.reject(new Error(reason));
    }
  }

  private ensureConnected(): void {
    if (!this.client?.connected) {
      throw new Error('WebSocket is not connected');
    }
  }

  private generateId(): string {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return crypto.randomUUID();
    }
    return `rpc-${Date.now()}-${Math.random().toString(16).slice(2)}`;
  }
}
