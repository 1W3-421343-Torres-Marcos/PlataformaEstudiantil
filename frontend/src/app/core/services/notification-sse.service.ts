import { Injectable, inject, signal } from '@angular/core';
import { NotificationView } from '../models/engagement.models';
import { EngagementService } from './engagement.service';

@Injectable({ providedIn: 'root' })
export class NotificationSseService {
  private readonly engagementService = inject(EngagementService);

  readonly notifications = signal<NotificationView[]>([]);
  readonly unreadCount = signal(0);
  readonly connected = signal(false);
  readonly reconnecting = signal(false);

  backoffBaseMs = 1000;
  eventSourceFactory: (url: string) => EventSource = (url) => new EventSource(url);

  private currentSource: EventSource | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectAttempt = 0;
  private manuallyDisconnected = true;

  connect(): void {
    this.manuallyDisconnected = false;
    this.clearReconnectTimer();
    this.closeCurrentSource();
    this.reconnectAttempt = 0;

    this.engagementService.listNotifications(30).subscribe({
      next: (inbox) => {
        this.notifications.set(inbox.items);
        this.unreadCount.set(inbox.unreadCount);
      },
      error: () => {
        // Silencioso si aun no hay notificaciones disponibles; el stream sigue intentando
      }
    });

    this.openStreamWithFreshTicket();
  }

  disconnect(): void {
    this.manuallyDisconnected = true;
    this.clearReconnectTimer();
    this.closeCurrentSource();
    this.connected.set(false);
    this.reconnecting.set(false);
    this.reconnectAttempt = 0;
    this.notifications.set([]);
    this.unreadCount.set(0);
  }

  refreshInbox(limit = 30): void {
    this.engagementService.listNotifications(limit).subscribe({
      next: (inbox) => {
        this.notifications.set(inbox.items);
        this.unreadCount.set(inbox.unreadCount);
      }
    });
  }

  markRead(notificationId: string): void {
    this.engagementService.markNotificationRead(notificationId).subscribe({
      next: (updated) => {
        this.notifications.update((items) =>
          items.map((item) => (item.id === notificationId ? updated : item))
        );
        const unread = this.notifications().filter((item) => !item.read).length;
        this.unreadCount.set(unread);
      }
    });
  }

  markAllRead(): void {
    this.engagementService.markAllNotificationsRead().subscribe({
      next: (res) => {
        const nowIso = new Date().toISOString();
        this.notifications.update((items) =>
          items.map((item) => (item.read ? item : { ...item, read: true, readAt: nowIso }))
        );
        this.unreadCount.set(res.unreadCount);
      }
    });
  }

  private openStreamWithFreshTicket(): void {
    if (this.manuallyDisconnected) {
      return;
    }

    this.engagementService.issueStreamTicket().subscribe({
      next: (ticketRes) => {
        if (this.manuallyDisconnected) {
          return;
        }
        const source = this.eventSourceFactory(ticketRes.streamPath);
        this.closeCurrentSource();
        this.currentSource = source;

        source.onopen = () => {
          this.connected.set(true);
          this.reconnecting.set(false);
          this.reconnectAttempt = 0;
        };

        source.addEventListener('unread-count', (event: Event) => {
          const msg = event as MessageEvent<string>;
          try {
            const parsed = JSON.parse(msg.data) as { unreadCount?: number };
            if (typeof parsed.unreadCount === 'number') {
              this.unreadCount.set(parsed.unreadCount);
            }
          } catch {
            // ignorar frame malformado
          }
          this.connected.set(true);
          this.reconnecting.set(false);
          this.reconnectAttempt = 0;
        });

        source.addEventListener('notification', (event: Event) => {
          const msg = event as MessageEvent<string>;
          try {
            const item = JSON.parse(msg.data) as NotificationView;
            this.notifications.update((current) => [
              item,
              ...current.filter((existing) => existing.id !== item.id)
            ]);
          } catch {
            // ignorar frame malformado
          }
          this.connected.set(true);
          this.reconnecting.set(false);
          this.reconnectAttempt = 0;
        });

        source.addEventListener('heartbeat', () => {
          this.connected.set(true);
          this.reconnecting.set(false);
        });

        source.onerror = () => {
          source.close();
          if (this.currentSource === source) {
            this.currentSource = null;
          }
          this.connected.set(false);
          this.scheduleReconnectWithFreshTicket();
        };
      },
      error: () => {
        this.connected.set(false);
        this.scheduleReconnectWithFreshTicket();
      }
    });
  }

  private scheduleReconnectWithFreshTicket(): void {
    if (this.manuallyDisconnected || this.reconnectTimer !== null) {
      return;
    }
    this.reconnecting.set(true);
    const delay = Math.min(this.backoffBaseMs * 2 ** this.reconnectAttempt, 30_000);
    this.reconnectAttempt += 1;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      if (!this.manuallyDisconnected) {
        this.openStreamWithFreshTicket();
      }
    }, delay);
  }

  private closeCurrentSource(): void {
    if (this.currentSource) {
      this.currentSource.close();
      this.currentSource = null;
    }
  }

  private clearReconnectTimer(): void {
    if (this.reconnectTimer !== null) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
  }
}
