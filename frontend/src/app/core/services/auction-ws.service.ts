import { Injectable, OnDestroy, inject, signal } from '@angular/core';
import { Subject } from 'rxjs';
import { AuctionView } from '../models/gamification.models';
import { GamificationService } from './gamification.service';

export type AuctionWsState = 'disconnected' | 'connecting' | 'connected' | 'reconnecting';

@Injectable({ providedIn: 'root' })
export class AuctionWsService implements OnDestroy {
  private readonly gamificationService = inject(GamificationService);

  private socket: WebSocket | null = null;
  private activeCourseId: string | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private retryAttempt = 0;
  private manualClose = false;

  readonly state = signal<AuctionWsState>('disconnected');
  readonly updates$ = new Subject<AuctionView>();

  connect(courseId: string): void {
    this.activeCourseId = courseId;
    this.manualClose = false;
    if (this.socket && this.socket.readyState === WebSocket.OPEN) {
      this.sendSubscribe(courseId);
      return;
    }
    this.openWithFreshTicket();
  }

  disconnect(): void {
    this.manualClose = true;
    this.activeCourseId = null;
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
    this.gamificationService.issueAuctionWsTicket().subscribe({
      next: (res) => {
        if (this.manualClose || !this.activeCourseId) {
          return;
        }
        const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
        const url = `${proto}//${window.location.host}/ws/auctions?ticket=${encodeURIComponent(res.ticket)}`;
        this.socket = new WebSocket(url);

        this.socket.onopen = () => {
          this.retryAttempt = 0;
          this.state.set('connected');
          if (this.activeCourseId) {
            this.sendSubscribe(this.activeCourseId);
          }
        };
        this.socket.onmessage = (ev) => {
          try {
            const parsed = JSON.parse(String(ev.data));
            if (parsed?.payload?.id) {
              this.updates$.next(parsed.payload as AuctionView);
            }
          } catch {
            // Ignora mensaje invalido
          }
        };
        this.socket.onclose = () => {
          this.socket = null;
          if (!this.manualClose && this.activeCourseId) {
            this.scheduleReconnect();
          } else {
            this.state.set('disconnected');
          }
        };
        this.socket.onerror = () => this.socket?.close();
      },
      error: () => {
        if (!this.manualClose && this.activeCourseId) {
          this.scheduleReconnect();
        }
      }
    });
  }

  private sendSubscribe(courseId: string): void {
    if (this.socket && this.socket.readyState === WebSocket.OPEN) {
      this.socket.send(JSON.stringify({ type: 'SUBSCRIBE', courseId }));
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
