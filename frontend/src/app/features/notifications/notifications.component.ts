import { DatePipe } from '@angular/common';
import { Component, OnInit, inject } from '@angular/core';
import { TranslatePipe } from '@ngx-translate/core';
import { Bell, Check, CheckCheck, LucideAngularModule, RefreshCw } from 'lucide-angular';
import { NotificationSseService } from '../../core/services/notification-sse.service';

@Component({
  selector: 'app-notifications',
  standalone: true,
  imports: [DatePipe, TranslatePipe, LucideAngularModule],
  templateUrl: './notifications.component.html'
})
export class NotificationsComponent implements OnInit {
  private readonly sseService = inject(NotificationSseService);

  readonly notifications = this.sseService.notifications;
  readonly unreadCount = this.sseService.unreadCount;
  readonly connected = this.sseService.connected;
  readonly reconnecting = this.sseService.reconnecting;

  readonly BellIcon = Bell;
  readonly CheckIcon = Check;
  readonly CheckAllIcon = CheckCheck;
  readonly RefreshIcon = RefreshCw;

  ngOnInit(): void {
    this.sseService.refreshInbox(50);
  }

  refresh(): void {
    this.sseService.refreshInbox(50);
  }

  markRead(id: string): void {
    this.sseService.markRead(id);
  }

  markAllRead(): void {
    this.sseService.markAllRead();
  }
}
