import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  AlertTriangle,
  CheckCircle2,
  Code2,
  History,
  LucideAngularModule,
  Play,
  Terminal
} from 'lucide-angular';
import {
  ChallengeView,
  SubmissionView
} from '../../core/models/academic.models';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { GamificationService } from '../../core/services/gamification.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';
import { MonacoEditorComponent } from '../../shared/components/monaco-editor/monaco-editor.component';
import { StatusBadgeComponent } from '../../shared/components/status-badge/status-badge.component';
import { TutorPanelComponent } from './tutor-panel/tutor-panel.component';

const JUDGE0_TO_MONACO_LANG: Record<number, string> = {
  71: 'python',
  62: 'java',
  63: 'javascript',
  54: 'cpp'
};

@Component({
  selector: 'app-workspace',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    TranslatePipe,
    LucideAngularModule,
    MonacoEditorComponent,
    StatusBadgeComponent,
    TutorPanelComponent
  ],
  templateUrl: './workspace.component.html'
})
export class WorkspaceComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly academicService = inject(AcademicService);
  private readonly authService = inject(AuthService);
  private readonly gamificationService = inject(GamificationService);
  private readonly destroyRef = inject(DestroyRef);

  private walletRefreshTimer: ReturnType<typeof setTimeout> | null = null;

  readonly CodeIcon = Code2;
  readonly PlayIcon = Play;
  readonly TerminalIcon = Terminal;
  readonly HistoryIcon = History;
  readonly CheckIcon = CheckCircle2;
  readonly AlertIcon = AlertTriangle;

  readonly courseId = signal<string>('');
  readonly challengeId = signal<string>('');
  readonly challenges = signal<Array<{ id: string; title: string }>>([]);
  readonly challenge = signal<ChallengeView | null>(null);
  readonly submissions = signal<SubmissionView[]>([]);
  readonly latestSubmission = signal<SubmissionView | null>(null);

  readonly activeCourse = this.authService.activeCourse;
  readonly readOnly = computed(() => this.activeCourse()?.status === 'ARCHIVED');
  readonly isManager = computed(() => {
    const role = this.authService.userRole();
    return role === 'ADMIN' || role === 'PROFESOR';
  });
  readonly alreadyPassed = computed(() =>
    this.submissions().some((s) => s.status === 'PASSED')
  );

  readonly sourceCode = signal<string>('');
  readonly selectedLanguageId = signal<number>(71);
  readonly theoreticalOptionIndex = signal<number>(0);
  readonly theoreticalFreeText = signal<string>('');

  readonly submitting = signal(false);
  readonly zeroLivesLocked = signal(false);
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

    this.route.queryParamMap.subscribe((params) => {
      const qCourseId = params.get('courseId') ?? this.authService.activeCourse()?.id ?? '';
      const qChallengeId = params.get('challengeId') ?? '';

      this.courseId.set(qCourseId);
      this.challengeId.set(qChallengeId);

      this.loadChallenges();
      if (qChallengeId) {
        this.loadChallenge(qChallengeId);
      }
    });
  }

  loadChallenges(): void {
    if (this.isManager()) {
      this.academicService.listChallenges().subscribe({
        next: (list) => {
          const items = list.map((ch) => ({ id: ch.id, title: ch.title }));
          this.challenges.set(items);
          if (!this.challengeId() && items.length > 0) {
            this.selectChallenge(items[0].id);
          }
        }
      });
      return;
    }

    const cId = this.courseId();
    if (!cId) {
      this.challenges.set([]);
      return;
    }

    this.academicService.getRoadmap(cId).subscribe({
      next: (roadmap) => {
        const seen = new Set<string>();
        const items: Array<{ id: string; title: string }> = [];
        for (const section of roadmap.sections) {
          if (!section.unlocked) {
            continue;
          }
          for (const node of section.nodes) {
            if (node.challengeId && !seen.has(node.challengeId)) {
              seen.add(node.challengeId);
              items.push({ id: node.challengeId, title: node.title });
            }
          }
        }
        this.challenges.set(items);
        if (!this.challengeId() && items.length > 0) {
          this.selectChallenge(items[0].id);
        }
      },
      error: () => {
        this.challenges.set([]);
      }
    });
  }

  selectChallenge(id: string): void {
    if (!id) {
      return;
    }
    this.challengeId.set(id);
    this.loadChallenge(id);
  }

  loadChallenge(id: string): void {
    this.apiError.set(null);
    this.academicService.getChallenge(id).subscribe({
      next: (item) => {
        this.challenge.set(item);
        this.sourceCode.set(item.starterCode ?? '');
        this.selectedLanguageId.set(item.languageId ?? 71);
        this.theoreticalOptionIndex.set(0);
        this.theoreticalFreeText.set('');
        this.latestSubmission.set(null);
        this.loadMySubmissions(id);
      },
      error: (err: unknown) =>
        this.apiError.set(parseApiError(err, 'workspace.errors.loadChallengeFailed'))
    });
  }

  loadMySubmissions(challengeId: string): void {
    const cId = this.courseId();
    if (!cId) {
      this.submissions.set([]);
      return;
    }
    this.academicService.listMySubmissions(cId, challengeId).subscribe({
      next: (list) => {
        this.submissions.set(list);
        if (list.length > 0 && !this.latestSubmission()) {
          this.latestSubmission.set(list[0]);
        }
      },
      error: () => {
        this.submissions.set([]);
      }
    });
  }

  submitSolution(): void {
    const cId = this.courseId();
    const current = this.challenge();
    if (!cId || !current || this.readOnly()) {
      return;
    }

    this.submitting.set(true);
    this.zeroLivesLocked.set(false);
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

    this.academicService.submitChallenge(cId, current.id, payload).subscribe({
      next: (submission) => {
        this.latestSubmission.set(submission);
        this.submissions.update((list) => [submission, ...list]);
        this.submitting.set(false);
        this.refreshWalletWithRabbitDelay(cId, submission.lifeLost || submission.status === 'PASSED');
      },
      error: (err: unknown) => {
        const parsed = parseApiError(err, 'workspace.errors.submitFailed');
        const locked = parsed.code === 'STUDENT_ZERO_LIVES_LOCKED';
        this.zeroLivesLocked.set(locked);
        this.apiError.set(parsed);
        this.submitting.set(false);
        if (locked) {
          this.refreshWalletWithRabbitDelay(cId, true);
        }
      }
    });
  }

  private refreshWalletWithRabbitDelay(courseId: string, scheduleFollowUp: boolean): void {
    this.gamificationService.refreshActiveWallet(courseId);
    if (!scheduleFollowUp) {
      return;
    }
    if (this.walletRefreshTimer !== null) {
      clearTimeout(this.walletRefreshTimer);
    }
    this.walletRefreshTimer = setTimeout(() => {
      this.walletRefreshTimer = null;
      this.gamificationService.refreshActiveWallet(courseId);
    }, 600);
  }

  formatFeedback(feedback: unknown): string {
    if (!feedback) {
      return '';
    }
    if (typeof feedback === 'string') {
      return feedback;
    }
    return JSON.stringify(feedback, null, 2);
  }
}
