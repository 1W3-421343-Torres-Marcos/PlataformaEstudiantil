import { Injectable, OnDestroy, inject, signal } from '@angular/core';
import { Subject } from 'rxjs';
import { ChatMessageView } from '../models/engagement.models';
import { EngagementService } from './engagement.service';

export type ChatWsState = 'disconnected' | 'connecting' | 'connected' | 'reconnecting';

@Injectable({ providedIn: 'root' })
export class ChatWsService implements OnDestroy {
  private readonly engagementService = inject(EngagementService);

  private socket: WebSocket | null = null;
  private activeChannelId: string | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private retryAttempt = 0;
  private manualClose = false;

  readonly state = signal<ChatWsState>('disconnected');
  readonly incomingMessage$ = new Subject<ChatMessageView>();

  connect(channelId: string): void {
    this.activeChannelId = channelId;
    this.manualClose = false;
    if (this.socket && this.socket.readyState === WebSocket.OPEN) {
      this.sendSubscribe(channelId);
      return;
    }
    this.openWithFreshTicket();
  }

  disconnect(): void {
    this.manualClose = true;
    this.activeChannelId = null;
    this.retryAttempt = 0;
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.socket) {
      this.socket.close();
      this.socket = null;
    }
    this.state.set('disconnected');
  }

  ngOnDestroy(): void {
    this.disconnect();
  }

  private openWithFreshTicket(): void {
    this.state.set(this.retryAttempt === 0 ? 'connecting' : 'reconnecting');
    this.engagementService.issueChatWsTicket().subscribe({
      next: (ticketView) => {
        if (this.manualClose || !this.activeChannelId) {
          return;
        }
        const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
        const url = `${proto}//${window.location.host}/ws/chat?ticket=${encodeURIComponent(ticketView.ticket)}`;
        this.socket = this.createWebSocket(url);

        this.socket.onopen = () => {
          this.retryAttempt = 0;
          this.state.set('connected');
          if (this.activeChannelId) {
            this.sendSubscribe(this.activeChannelId);
          }
        };

        this.socket.onmessage = (event) => {
          try {
            const parsed = JSON.parse(String(event.data));
            if (parsed?.type === 'CHAT_MESSAGE' && parsed?.payload) {
              this.incomingMessage$.next(parsed.payload as ChatMessageView);
            }
          } catch {
            // Ignora payload malformado
          }
        };

        this.socket.onclose = () => {
          this.socket = null;
          if (!this.manualClose && this.activeChannelId) {
            this.scheduleReconnect();
          } else {
            this.state.set('disconnected');
          }
        };

        this.socket.onerror = () => {
          this.socket?.close();
        };
      },
      error: () => {
        if (!this.manualClose && this.activeChannelId) {
          this.scheduleReconnect();
        }
      }
    });
  }

  protected createWebSocket(url: string): WebSocket {
    return new WebSocket(url);
  }

  private sendSubscribe(channelId: string): void {
    if (this.socket && this.socket.readyState === WebSocket.OPEN) {
      this.socket.send(JSON.stringify({ type: 'SUBSCRIBE', channelId }));
    }
  }

  private scheduleReconnect(): void {
    this.state.set('reconnecting');
    const delayMs = Math.min(30_000, 1000 * Math.pow(2, this.retryAttempt));
    this.retryAttempt += 1;
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
    }
    this.reconnectTimer = setTimeout(() => this.openWithFreshTicket(), delayMs);
  }
}
