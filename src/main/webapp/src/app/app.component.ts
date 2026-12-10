import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatBadgeModule } from '@angular/material/badge';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatDividerModule } from '@angular/material/divider';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Subscription } from 'rxjs';
import {
  ConnectionState,
  NotificationMessage,
  RpcLogEntry,
  TopicMessage
} from './models/websocket.models';
import { WebSocketService } from './services/websocket.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    MatBadgeModule,
    MatButtonModule,
    MatCardModule,
    MatChipsModule,
    MatDividerModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressSpinnerModule,
    MatSelectModule,
    MatSnackBarModule,
    MatToolbarModule,
    MatTooltipModule
  ],
  templateUrl: './app.component.html',
  styleUrl: './app.component.scss'
})
export class AppComponent implements OnInit, OnDestroy {
  protected readonly wsService = inject(WebSocketService);
  private readonly snackBar = inject(MatSnackBar);

  // Connection state
  protected readonly connectionState = signal<ConnectionState>('disconnected');

  // Topic messaging (/topic/messages)
  protected senderName = 'AngularUser';
  protected messageText = '';
  protected readonly topicMessages = signal<TopicMessage[]>([]);

  // Alert notifications (/topic/notification)
  protected readonly activeAlert = signal<NotificationMessage | null>(null);
  protected readonly notifications = signal<NotificationMessage[]>([]);
  protected readonly unreadAlerts = signal<number>(0);

  // WebSocket JSON-RPC (/app/rpc <-> /user/queue/rpc-reply)
  protected selectedRpcMethod = 'getServerTime';
  protected calcA = 21;
  protected calcB = 4;
  protected calcOperation = 'multiply';
  protected echoText = 'Spring Boot 4.0.5 + Java 21';
  protected readonly rpcBusy = signal<boolean>(false);
  protected readonly rpcLogs = signal<RpcLogEntry[]>([]);

  private readonly subscriptions = new Subscription();

  ngOnInit(): void {
    this.subscriptions.add(
      this.wsService.connectionState$.subscribe((state) => {
        this.connectionState.set(state);
      })
    );

    this.subscriptions.add(
      this.wsService.topicMessages$.subscribe((message) => {
        this.topicMessages.update((list) => [message, ...list]);
      })
    );

    this.subscriptions.add(
      this.wsService.notifications$.subscribe((notification) => {
        this.handleIncomingNotification(notification);
      })
    );

    this.wsService.connect();
  }

  ngOnDestroy(): void {
    this.subscriptions.unsubscribe();
  }

  protected toggleConnection(): void {
    if (this.connectionState() === 'disconnected') {
      this.wsService.connect();
    } else {
      this.wsService.disconnect();
    }
  }

  protected sendTopicMessage(): void {
    const content = this.messageText.trim();
    if (!content || this.connectionState() !== 'connected') {
      return;
    }

    const sender = this.senderName.trim() || 'Anonymous';
    this.wsService.sendTopicMessage(sender, content);
    this.messageText = '';
  }

  protected clearTopicMessages(): void {
    this.topicMessages.set([]);
  }

  protected dismissAlertBanner(): void {
    this.activeAlert.set(null);
    this.unreadAlerts.set(0);
  }

  protected markAlertsRead(): void {
    this.unreadAlerts.set(0);
  }

  protected async invokeRpc(methodOverride?: string): Promise<void> {
    if (this.connectionState() !== 'connected' || this.rpcBusy()) {
      return;
    }

    const method = methodOverride ?? this.selectedRpcMethod;
    const params = this.buildRpcParams(method);
    const startedAt = performance.now();

    this.rpcBusy.set(true);
    try {
      const response = await this.wsService.callRpc(method, params);
      const durationMs = Math.round(performance.now() - startedAt);

      this.rpcLogs.update((logs) => [
        {
          id: response.id,
          method,
          params,
          response,
          durationMs,
          timestamp: new Date().toLocaleTimeString()
        },
        ...logs.slice(0, 14)
      ]);
    } catch (error) {
      const durationMs = Math.round(performance.now() - startedAt);
      const errorMessage = error instanceof Error ? error.message : String(error);

      this.rpcLogs.update((logs) => [
        {
          id: 'client-error',
          method,
          params,
          errorMessage,
          durationMs,
          timestamp: new Date().toLocaleTimeString()
        },
        ...logs.slice(0, 14)
      ]);
    } finally {
      this.rpcBusy.set(false);
    }
  }

  protected formatJson(value: unknown): string {
    return JSON.stringify(value, null, 2);
  }

  private buildRpcParams(method: string): Record<string, unknown> {
    switch (method) {
      case 'calculate':
        return {
          operation: this.calcOperation,
          a: Number(this.calcA),
          b: Number(this.calcB)
        };
      case 'echo':
        return { text: this.echoText };
      default:
        return {};
    }
  }

  private handleIncomingNotification(notification: NotificationMessage): void {
    this.activeAlert.set(notification);
    this.notifications.update((list) => [notification, ...list]);
    this.unreadAlerts.update((count) => count + 1);

    this.snackBar.open(
      `${notification.title}: ${notification.serverTime}`,
      'DISMISS',
      {
        duration: 10000,
        horizontalPosition: 'right',
        verticalPosition: 'top',
        panelClass: ['notification-alert-snackbar']
      }
    );
  }
}
