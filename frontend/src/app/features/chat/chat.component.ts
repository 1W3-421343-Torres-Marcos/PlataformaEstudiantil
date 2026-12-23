import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  AlertTriangle,
  Flag,
  LucideAngularModule,
  MessageSquare,
  Quote,
  Send,
  Shield
} from 'lucide-angular';
import { Subscription } from 'rxjs';
import { AuthService } from '../../core/services/auth.service';
import { AcademicService } from '../../core/services/academic.service';
import { ChatWsService } from '../../core/services/chat-ws.service';
import { EngagementService } from '../../core/services/engagement.service';
import {
  ChatChannelView,
  ChatMessageView,
  ChatModerationQueueView
} from '../../core/models/engagement.models';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-chat',
  standalone: true,
  imports: [FormsModule, TranslatePipe, LucideAngularModule],
  templateUrl: './chat.component.html'
})
export class ChatComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly authService = inject(AuthService);
  private readonly academicService = inject(AcademicService);
  private readonly engagementService = inject(EngagementService);
  readonly chatWs = inject(ChatWsService);

  readonly MessageSquareIcon = MessageSquare;
  readonly SendIcon = Send;
  readonly QuoteIcon = Quote;
  readonly FlagIcon = Flag;
  readonly ShieldIcon = Shield;
  readonly AlertTriangleIcon = AlertTriangle;

  private wsSub: Subscription | null = null;

  readonly courseId = signal('');
  readonly archivedReadOnly = signal(false);
  readonly channels = signal<ChatChannelView[]>([]);
  readonly selectedChannel = signal<ChatChannelView | null>(null);
  readonly messages = signal<ChatMessageView[]>([]);
  readonly moderationQueue = signal<ChatModerationQueueView | null>(null);

  readonly draft = signal('');
  readonly replyTarget = signal<ChatMessageView | null>(null);
  readonly reportTarget = signal<ChatMessageView | null>(null);
  readonly reportReason = signal('');
  readonly appealTarget = signal<ChatMessageView | null>(null);
  readonly appealReason = signal('');
  readonly resolutionNote = signal('');

  readonly sending = signal(false);
  readonly error = signal<ParsedApiError | null>(null);
  readonly noticeKey = signal<string | null>(null);

  readonly isStaff = () => {
    const role = this.authService.userRole();
    return role === 'ADMIN' || role === 'PROFESOR';
  };

  ngOnInit(): void {
    const paramCourseId = this.route.snapshot.paramMap.get('courseId');
    this.wsSub = this.chatWs.incomingMessage$.subscribe((msg) => {
      if (msg.channelId === this.selectedChannel()?.id) {
        this.messages.update((list) =>
          list.some((m) => m.id === msg.id) ? list : [...list, msg]
        );
      }
    });

    if (paramCourseId) {
      this.courseId.set(paramCourseId);
      this.loadCourseChat(paramCourseId);
    } else {
      this.academicService.listMyCourses().subscribe({
        next: (courses) => {
          const first = courses[0];
          if (first) {
            this.courseId.set(first.id);
            this.archivedReadOnly.set(first.status === 'ARCHIVED');
            this.loadCourseChat(first.id);
          }
        }
      });
    }
  }

  ngOnDestroy(): void {
    this.wsSub?.unsubscribe();
    this.chatWs.disconnect();
  }

  loadCourseChat(courseId: string): void {
    this.error.set(null);
    this.engagementService.listChatChannels(courseId).subscribe({
      next: (list) => {
        this.channels.set(list);
        if (list.length > 0 && !this.selectedChannel()) {
          this.selectChannel(list[0]);
        }
      },
      error: (err: unknown) => this.error.set(parseApiError(err, 'chat.errors.loadFailed'))
    });
    if (this.isStaff()) {
      this.loadModerationQueue(courseId);
    }
  }

  selectChannel(channel: ChatChannelView): void {
    this.selectedChannel.set(channel);
    this.replyTarget.set(null);
    this.error.set(null);
    this.engagementService.listChatMessages(channel.id).subscribe({
      next: (msgs) => this.messages.set(msgs),
      error: (err: unknown) => this.error.set(parseApiError(err, 'chat.errors.loadFailed'))
    });
    this.chatWs.connect(channel.id);
  }

  insertFormat(token: '**' | '*' | '`'): void {
    this.draft.update((current) => `${current}${current ? ' ' : ''}${token}texto${token}`);
  }

  sendMessage(): void {
    const channel = this.selectedChannel();
    const content = this.draft().trim();
    if (!channel || !content || this.sending() || this.archivedReadOnly()) {
      return;
    }
    this.sending.set(true);
    this.error.set(null);
    this.noticeKey.set(null);

    const reply = this.replyTarget();
    this.engagementService
      .sendChatMessage(channel.id, {
        content,
        replyToMessageId: reply?.id ?? null,
        quoteText: reply ? reply.content.slice(0, 140) : null
      })
      .subscribe({
        next: (saved) => {
          this.sending.set(false);
          this.draft.set('');
          this.replyTarget.set(null);
          this.messages.update((list) =>
            list.some((m) => m.id === saved.id) ? list : [...list, saved]
          );
          if (saved.blockedByModeration) {
            this.noticeKey.set('chat.moderation.blockedNotice');
          }
        },
        error: (err: unknown) => {
          this.sending.set(false);
          const parsed = parseApiError(err, 'chat.errors.sendFailed');
          this.error.set(parsed);
          if (parsed.code === 'COURSE_ARCHIVED_CHAT_READ_ONLY') {
            this.archivedReadOnly.set(true);
          }
        }
      });
  }

  submitAppeal(): void {
    const target = this.appealTarget();
    const reason = this.appealReason().trim();
    if (!target || reason.length < 3) {
      return;
    }
    this.engagementService.createChatAppeal(target.channelId, target.id, reason).subscribe({
      next: () => {
        this.appealTarget.set(null);
        this.appealReason.set('');
        this.noticeKey.set('chat.moderation.appealSent');
      },
      error: (err: unknown) => this.error.set(parseApiError(err, 'chat.errors.appealFailed'))
    });
  }

  submitReport(): void {
    const target = this.reportTarget();
    const reason = this.reportReason().trim();
    if (!target || reason.length < 3) {
      return;
    }
    this.engagementService.reportChatMessage(target.channelId, target.id, reason).subscribe({
      next: () => {
        this.reportTarget.set(null);
        this.reportReason.set('');
        this.noticeKey.set('chat.moderation.reportSent');
      },
      error: (err: unknown) => this.error.set(parseApiError(err, 'chat.errors.reportFailed'))
    });
  }

  loadModerationQueue(courseId: string): void {
    this.engagementService.getChatModerationQueue(courseId).subscribe({
      next: (queue) => this.moderationQueue.set(queue),
      error: () => {
        // Silencioso para evitar ruido en alumnos o cursos sin cola
      }
    });
  }

  resolveAppeal(appealId: string, decision: 'APPROVE' | 'REJECT'): void {
    const note = this.resolutionNote().trim() || 'Resuelto por docente';
    this.engagementService.resolveChatAppeal(appealId, decision, note).subscribe({
      next: () => {
        this.resolutionNote.set('');
        this.loadModerationQueue(this.courseId());
        const ch = this.selectedChannel();
        if (ch) {
          this.selectChannel(ch);
        }
      },
      error: (err: unknown) => this.error.set(parseApiError(err, 'chat.errors.resolveFailed'))
    });
  }

  resolveReport(reportId: string, decision: 'KEEP' | 'REMOVE'): void {
    const note = this.resolutionNote().trim() || 'Revisado por docente';
    this.engagementService.resolveChatReport(reportId, decision, note).subscribe({
      next: () => {
        this.resolutionNote.set('');
        this.loadModerationQueue(this.courseId());
      },
      error: (err: unknown) => this.error.set(parseApiError(err, 'chat.errors.resolveFailed'))
    });
  }
}
