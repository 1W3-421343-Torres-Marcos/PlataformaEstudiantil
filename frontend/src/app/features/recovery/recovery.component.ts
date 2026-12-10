import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  AlertTriangle,
  CheckCircle2,
  HeartPulse,
  LucideAngularModule,
  Play,
  RefreshCw,
  Terminal
} from 'lucide-angular';
import { ChallengeView, SubmissionView } from '../../core/models/academic.models';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { GamificationService } from '../../core/services/gamification.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';
import { MonacoEditorComponent } from '../../shared/components/monaco-editor/monaco-editor.component';

const JUDGE0_TO_MONACO_LANG: Record<number, string> = {
  71: 'python',
  62: 'java',
  63: 'javascript',
  54: 'cpp'
};

@Component({
  selector: 'app-recovery',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule, MonacoEditorComponent],
  templateUrl: './recovery.component.html'
})
export class RecoveryComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly academicService = inject(AcademicService);
  private readonly authService = inject(AuthService);
  private readonly gamificationService = inject(GamificationService);
  private readonly destroyRef = inject(DestroyRef);

  private walletRefreshTimer: ReturnType<typeof setTimeout> | null = null;

  readonly RecoveryIcon = HeartPulse;
  readonly PlayIcon = Play;
  readonly TerminalIcon = Terminal;
  readonly CheckIcon = CheckCircle2;
  readonly AlertIcon = AlertTriangle;
  readonly RefreshIcon = RefreshCw;

  readonly courseId = signal<string>('');
  readonly activeCourse = this.authService.activeCourse;
  readonly challenge = signal<ChallengeView | null>(null);
  readonly latestSubmission = signal<SubmissionView | null>(null);

  readonly sourceCode = signal<string>('');
  readonly selectedLanguageId = signal<number>(71);
  readonly theoreticalOptionIndex = signal<number>(0);
  readonly theoreticalFreeText = signal<string>('');

  readonly loadingChallenge = signal(false);
  readonly submitting = signal(false);
  readonly recoveryNotRequired = signal(false);
  readonly recoveryPoolEmpty = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);

  readonly monacoLanguage = computed(
    () => JUDGE0_TO_MONACO_LANG[this.selectedLanguageId()] ?? 'python'
  );

  ngOnInit(): void {
    this.destroyRef.onDestroy(() => {
      if (this.walletRefreshTimer !== null) {
        clearTimeout(this.walletRefreshTimer);
        this.walletRefreshTimer = null;
      }
    });

    this.route.paramMap.subscribe((params) => {
      const id = params.get('courseId') ?? this.authService.activeCourse()?.id ?? '';
      this.courseId.set(id);
      if (id) {
        this.loadRecoveryChallenge();
      }
    });
  }

  loadRecoveryChallenge(): void {
    const id = this.courseId();
    if (!id) {
      return;
    }
    this.loadingChallenge.set(true);
    this.apiError.set(null);
    this.recoveryNotRequired.set(false);
    this.recoveryPoolEmpty.set(false);

    this.academicService.nextLifeRecovery(id).subscribe({
      next: (ch) => {
        this.challenge.set(ch);
        this.sourceCode.set(ch.starterCode ?? '');
        this.selectedLanguageId.set(ch.languageId ?? 71);
        this.theoreticalOptionIndex.set(0);
        this.theoreticalFreeText.set('');
        this.loadingChallenge.set(false);
      },
      error: (err: unknown) => {
        const parsed = parseApiError(err, 'recovery.errors.loadFailed');
        this.challenge.set(null);
        if (parsed.code === 'RECOVERY_NOT_REQUIRED') {
          this.recoveryNotRequired.set(true);
        } else if (parsed.code === 'RECOVERY_POOL_EMPTY') {
          this.recoveryPoolEmpty.set(true);
        } else {
          this.apiError.set(parsed);
        }
        this.loadingChallenge.set(false);
      }
    });
  }

  submitRecovery(): void {
    const id = this.courseId();
    const current = this.challenge();
    if (!id || !current) {
      return;
    }
    this.submitting.set(true);
    this.apiError.set(null);

    const payload =
      current.category === 'PRACTICAL'
        ? {
            sourceCode: this.sourceCode(),
            languageId: Number(this.selectedLanguageId()),
            theoreticalAnswer: null
          }
        : {
            sourceCode: null,
            languageId: null,
            theoreticalAnswer:
              current.theoreticalConfig?.options && current.theoreticalConfig.options.length > 0
                ? { selectedIndex: this.theoreticalOptionIndex() }
                : { text: this.theoreticalFreeText() }
          };

    this.academicService.submitLifeRecovery(id, payload).subscribe({
      next: (res) => {
        this.latestSubmission.set(res);
        this.submitting.set(false);
        if (res.status === 'PASSED') {
          this.gamificationService.refreshActiveWallet(id);
          if (this.walletRefreshTimer !== null) {
            clearTimeout(this.walletRefreshTimer);
          }
          this.walletRefreshTimer = setTimeout(() => {
            this.walletRefreshTimer = null;
            this.gamificationService.refreshActiveWallet(id);
          }, 600);
        }
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'recovery.errors.submitFailed'));
        this.submitting.set(false);
      }
    });
  }

  formatFeedback(feedback: unknown): string {
    if (!feedback) {
      return '';
    }
    return typeof feedback === 'string' ? feedback : JSON.stringify(feedback, null, 2);
  }
}
