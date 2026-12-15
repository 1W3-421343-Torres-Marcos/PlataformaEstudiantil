import { Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TranslatePipe } from '@ngx-translate/core';
import {
  AlertTriangle,
  Bot,
  LucideAngularModule,
  RefreshCw,
  Scale,
  Send,
  ShieldAlert,
  Sparkles
} from 'lucide-angular';
import {
  AiAppealResponse,
  AiEvaluationResponse,
  ChallengeRiskLevel
} from '../../../core/models/ai.models';
import { AiService } from '../../../core/services/ai.service';
import { ParsedApiError, parseApiError } from '../../../core/utils/api-error.util';

export interface TutorChatTurn {
  role: 'user' | 'assistant';
  content: string;
  createdAt: string;
  offTopicRedirected?: boolean;
  regeneratedByAntiLeak?: boolean;
}

@Component({
  selector: 'app-tutor-panel',
  standalone: true,
  imports: [FormsModule, TranslatePipe, LucideAngularModule],
  templateUrl: './tutor-panel.component.html'
})
export class TutorPanelComponent {
  private readonly aiService = inject(AiService);

  readonly BotIcon = Bot;
  readonly SendIcon = Send;
  readonly SparklesIcon = Sparkles;
  readonly AlertIcon = AlertTriangle;
  readonly ScaleIcon = Scale;
  readonly RefreshIcon = RefreshCw;
  readonly ShieldIcon = ShieldAlert;

  readonly courseId = input<string>('');
  readonly challengeId = input<string>('');
  readonly challengeTitle = input<string>('');
  readonly challengeStatement = input<string>('');
  readonly challengeSubtype = input<string>('ALGORITHMS');
  readonly language = input<string>('python');
  readonly studentCode = input<string>('');
  readonly latestSubmissionId = input<string | null>(null);
  readonly readOnly = input<boolean>(false);

  readonly activeTab = signal<'TUTOR' | 'EVALUATION'>('TUTOR');
  readonly messageInput = signal('');
  readonly sending = signal(false);
  readonly sessionId = signal<string | null>(null);
  readonly riskLevel = signal<ChallengeRiskLevel | null>(null);
  readonly hintLevel = signal<number>(1);
  readonly tutorAvailable = signal<boolean>(true);
  readonly modelUsed = signal<string | null>(null);
  readonly messages = signal<TutorChatTurn[]>([]);

  readonly loadingEvaluation = signal(false);
  readonly evaluation = signal<AiEvaluationResponse | null>(null);
  readonly appealReason = signal('');
  readonly submittingAppeal = signal(false);
  readonly createdAppeal = signal<AiAppealResponse | null>(null);
  readonly appealSuccess = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);

  readonly dimensionRows = computed(() => {
    const evalData = this.evaluation();
    if (!evalData) {
      return [];
    }
    const d = evalData.dimensions;
    return [
      { key: 'autonomy', score: d.autonomy.score, weightPct: Math.round(d.autonomy.weight * 100) },
      { key: 'clarity', score: d.clarity.score, weightPct: Math.round(d.clarity.weight * 100) },
      { key: 'progression', score: d.progression.score, weightPct: Math.round(d.progression.weight * 100) },
      { key: 'limits', score: d.limits.score, weightPct: Math.round(d.limits.weight * 100) },
      { key: 'efficiency', score: d.efficiency.score, weightPct: Math.round(d.efficiency.weight * 100) }
    ];
  });

  readonly canAppeal = computed(() => {
    const ev = this.evaluation();
    return (
      !this.readOnly() &&
      ev !== null &&
      (ev.status === 'COMPLETED' || ev.status === 'NEUTRAL_TUTOR_DOWN' || ev.status === 'OVERRIDDEN')
    );
  });

  selectTab(tab: 'TUTOR' | 'EVALUATION'): void {
    this.activeTab.set(tab);
    this.apiError.set(null);
    if (tab === 'EVALUATION' && !this.evaluation() && this.courseId()) {
      this.loadEvaluation();
    }
  }

  sendMessage(): void {
    const text = this.messageInput().trim();
    const cId = this.courseId();
    const chId = this.challengeId();
    if (!text || !cId || !chId || this.readOnly() || this.sending()) {
      return;
    }

    this.sending.set(true);
    this.apiError.set(null);
    this.messages.update((list) => [
      ...list,
      { role: 'user', content: text, createdAt: new Date().toISOString() }
    ]);
    this.messageInput.set('');

    this.aiService
      .sendTutorMessage({
        course_id: cId,
        challenge_id: chId,
        session_id: this.sessionId(),
        challenge_title: this.challengeTitle() || chId,
        challenge_statement: this.challengeStatement(),
        challenge_subtype: this.challengeSubtype() || 'ALGORITHMS',
        language: this.language() || 'python',
        student_code: this.studentCode() || null,
        student_message: text
      })
      .subscribe({
        next: (resp) => {
          this.sessionId.set(resp.sessionId);
          this.riskLevel.set(resp.riskLevel);
          this.hintLevel.set(resp.hintLevel);
          this.tutorAvailable.set(resp.tutorAvailable);
          this.modelUsed.set(resp.modelUsed);
          this.messages.update((list) => [
            ...list,
            {
              role: 'assistant',
              content: resp.reply,
              createdAt: resp.createdAt,
              offTopicRedirected: resp.offTopicRedirected,
              regeneratedByAntiLeak: resp.regeneratedByAntiLeak
            }
          ]);
          this.sending.set(false);
        },
        error: (err) => {
          this.apiError.set(parseApiError(err, 'ai.tutor.errors.sendFailed'));
          this.sending.set(false);
        }
      });
  }

  loadEvaluation(): void {
    const cId = this.courseId();
    if (!cId) {
      return;
    }
    this.loadingEvaluation.set(true);
    this.apiError.set(null);

    const subId = this.latestSubmissionId();
    if (subId) {
      this.aiService.getEvaluationBySubmission(cId, subId).subscribe({
        next: (ev) => {
          this.evaluation.set(ev);
          this.loadingEvaluation.set(false);
        },
        error: (err) => {
          const parsed = parseApiError(err, 'ai.evaluation.errors.loadFailed');
          if (parsed.code === 'AI_EVALUATION_NOT_FOUND') {
            this.loadLatestEvaluationForChallenge(cId);
            return;
          }
          this.evaluation.set(null);
          this.apiError.set(parsed);
          this.loadingEvaluation.set(false);
        }
      });
      return;
    }

    this.loadLatestEvaluationForChallenge(cId);
  }

  private loadLatestEvaluationForChallenge(courseId: string): void {
    this.aiService.listMyEvaluations(courseId).subscribe({
      next: ({ items }) => {
        const chId = this.challengeId();
        const matching = chId ? items.find((item) => item.challengeId === chId) : items[0];
        this.evaluation.set(matching ?? null);
        this.loadingEvaluation.set(false);
      },
      error: (err) => {
        this.evaluation.set(null);
        this.apiError.set(parseApiError(err, 'ai.evaluation.errors.loadFailed'));
        this.loadingEvaluation.set(false);
      }
    });
  }

  submitAppeal(): void {
    const ev = this.evaluation();
    const cId = this.courseId();
    const reason = this.appealReason().trim();
    if (!ev || !cId || reason.length < 5 || this.submittingAppeal() || !this.canAppeal()) {
      return;
    }

    this.submittingAppeal.set(true);
    this.apiError.set(null);
    this.appealSuccess.set(false);

    this.aiService
      .createAppeal(cId, {
        evaluation_id: ev.id,
        reason
      })
      .subscribe({
        next: (appeal) => {
          this.createdAppeal.set(appeal);
          this.appealReason.set('');
          this.appealSuccess.set(true);
          this.submittingAppeal.set(false);
        },
        error: (err) => {
          this.apiError.set(parseApiError(err, 'ai.appeals.errors.createFailed'));
          this.submittingAppeal.set(false);
        }
      });
  }
}
