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

@Injectable({
  providedIn: 'root'
})
export class WebSocketService implements OnDestroy {
  readonly brokerUrl: string;

  private client: Client | null = null;
  private subscriptions: StompSubscription[] = [];
  private readonly pendingRpcCalls = new Map<string, PendingRpc>();

  private readonly connectionStateSubject = new BehaviorSubject<ConnectionState>('disconnected');
  private readonly topicMessagesSubject = new Subject<TopicMessage>();
  private readonly notificationsSubject = new Subject<NotificationMessage>();

  readonly connectionState$: Observable<ConnectionState> = this.connectionStateSubject.asObservable();
  readonly topicMessages$: Observable<TopicMessage> = this.topicMessagesSubject.asObservable();
  readonly notifications$: Observable<NotificationMessage> = this.notificationsSubject.asObservable();

  constructor(private readonly ngZone: NgZone) {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    this.brokerUrl =
      window.location.port === '4200'
        ? 'ws://localhost:8080/ws'
        : `${protocol}//${window.location.host}/ws`;
  }

  connect(): void {
    if (this.client?.active) {
      return;
    }

    this.connectionStateSubject.next('connecting');

    this.client = new Client({
      brokerURL: this.brokerUrl,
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
          console.error('STOMP error:', frame.headers['message'], frame.body);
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

  ngOnDestroy(): void {
    this.disconnect();
  }

  private subscribeChannels(): void {
    this.clearSubscriptions();
    if (!this.client) {
      return;
    }

    // 1. Broadcast chat/messages topic
    this.subscriptions.push(
      this.client.subscribe('/topic/messages', (frame: IMessage) => {
        const message = JSON.parse(frame.body) as TopicMessage;
        this.ngZone.run(() => this.topicMessagesSubject.next(message));
      })
    );

    // 2. Scheduled 5-minute current-time alert notifications topic
    this.subscriptions.push(
      this.client.subscribe('/topic/notification', (frame: IMessage) => {
        const notification = JSON.parse(frame.body) as NotificationMessage;
        this.ngZone.run(() => this.notificationsSubject.next(notification));
      })
    );

    // 3. Per-session JSON-RPC reply queue
    this.subscriptions.push(
      this.client.subscribe('/user/queue/rpc-reply', (frame: IMessage) => {
        const response = JSON.parse(frame.body) as RpcResponse;
        this.ngZone.run(() => this.handleRpcReply(response));
      })
    );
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
