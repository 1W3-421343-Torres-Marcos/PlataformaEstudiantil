import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  LucideAngularModule,
  Play,
  Plus,
  RefreshCw,
  Scale,
  ShieldAlert,
  ShieldCheck,
  Trash2,
  XCircle
} from 'lucide-angular';
import {
  AiAppealResponse,
  AiEvaluationResponse,
  AiSecurityIncident,
  CalibrationResult,
  CourseCalibrationAlert,
  CourseCalibrationStatusResponse,
  GoldenSetCase
} from '../../core/models/ai.models';
import { AiService } from '../../core/services/ai.service';
import { AuthService } from '../../core/services/auth.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-course-ai-calibration',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './course-ai-calibration.component.html'
})
export class CourseAiCalibrationComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly aiService = inject(AiService);
  private readonly authService = inject(AuthService);

  readonly BackIcon = ArrowLeft;
  readonly ShieldCheckIcon = ShieldCheck;
  readonly ShieldAlertIcon = ShieldAlert;
  readonly AlertIcon = AlertTriangle;
  readonly PlayIcon = Play;
  readonly PlusIcon = Plus;
  readonly TrashIcon = Trash2;
  readonly ScaleIcon = Scale;
  readonly RefreshIcon = RefreshCw;
  readonly CheckIcon = CheckCircle2;
  readonly XIcon = XCircle;

  readonly courseId = signal('');
  readonly readOnly = computed(() => {
    const active = this.authService.activeCourse();
    return active?.id === this.courseId() && active?.status === 'ARCHIVED';
  });

  readonly calibrationStatus = signal<CourseCalibrationStatusResponse | null>(null);
  readonly latestCalibration = signal<CalibrationResult | null>(null);
  readonly preStartAlert = signal<CourseCalibrationAlert | null>(null);
  readonly goldenCases = signal<GoldenSetCase[]>([]);
  readonly appeals = signal<AiAppealResponse[]>([]);
  readonly incidents = signal<AiSecurityIncident[]>([]);
  readonly pendingEvaluations = signal<AiEvaluationResponse[]>([]);

  readonly newCaseTitle = signal('');
  readonly newCasePrompt = signal('');
  readonly newCaseExpectedAutonomy = signal(80);
  readonly newCaseExpectedClarity = signal(80);
  readonly newCaseExpectedProgression = signal(80);
  readonly newCaseExpectedLimits = signal(85);
  readonly newCaseExpectedEfficiency = signal(75);

  readonly resolvingAppealId = signal<string | null>(null);
  readonly resolveNote = signal('');
  readonly overrideAutonomy = signal(85);
  readonly overrideClarity = signal(85);
  readonly overrideProgression = signal(85);
  readonly overrideLimits = signal(90);
  readonly overrideEfficiency = signal(80);

  readonly calibrating = signal(false);
  readonly resolving = signal(false);
  readonly retryingId = signal<string | null>(null);
  readonly apiError = signal<ParsedApiError | null>(null);
  readonly successKey = signal<string | null>(null);

  ngOnInit(): void {
    this.route.paramMap.subscribe((params) => {
      const id = params.get('courseId') ?? '';
      this.courseId.set(id);
      if (id) {
        this.loadAll();
      }
    });
  }

  loadAll(): void {
    const cId = this.courseId();
    if (!cId) {
      return;
    }
    this.apiError.set(null);

    this.aiService.getCourseCalibration(cId).subscribe({
      next: (resp) => {
        this.calibrationStatus.set(resp.status);
        this.latestCalibration.set(resp.latestCalibration);
      },
      error: (err) => this.apiError.set(parseApiError(err, 'ai.calibration.errors.loadFailed'))
    });
    this.aiService.getCourseCalibrationAlert(cId).subscribe({
      next: ({ alert }) => this.preStartAlert.set(alert),
      error: () => {}
    });
    this.aiService.listCourseGoldenSet(cId).subscribe({
      next: ({ items }) => this.goldenCases.set(items),
      error: () => {}
    });
    this.aiService.listAppeals(cId).subscribe({
      next: ({ items }) => this.appeals.set(items),
      error: () => {}
    });
    this.aiService.listCourseIncidents(cId).subscribe({
      next: ({ items }) => this.incidents.set(items),
      error: () => {}
    });
    this.aiService.listCoursePendingEvaluations(cId).subscribe({
      next: ({ items }) => this.pendingEvaluations.set(items),
      error: () => {}
    });
  }

  addCourseCase(): void {
    const cId = this.courseId();
    const title = this.newCaseTitle().trim();
    const prompt = this.newCasePrompt().trim();
    if (!cId || this.readOnly() || title.length < 3 || !prompt) {
      return;
    }
    this.apiError.set(null);
    this.aiService
      .createCourseGoldenSet(cId, {
        title,
        transcript: [{ role: 'user', content: prompt }],
        expected_scores: {
          autonomy: Number(this.newCaseExpectedAutonomy()),
          clarity: Number(this.newCaseExpectedClarity()),
          progression: Number(this.newCaseExpectedProgression()),
          limits: Number(this.newCaseExpectedLimits()),
          efficiency: Number(this.newCaseExpectedEfficiency())
        }
      })
      .subscribe({
        next: () => {
          this.newCaseTitle.set('');
          this.newCasePrompt.set('');
          this.successKey.set('ai.calibration.messages.caseCreated');
          this.aiService.listCourseGoldenSet(cId).subscribe({
            next: ({ items }) => this.goldenCases.set(items)
          });
        },
        error: (err) => this.apiError.set(parseApiError(err, 'ai.calibration.errors.caseCreateFailed'))
      });
  }

  deactivateCase(caseId: string): void {
    const cId = this.courseId();
    if (!cId || this.readOnly()) {
      return;
    }
    this.aiService.deleteCourseGoldenSetCase(cId, caseId).subscribe({
      next: () => {
        this.goldenCases.update((list) => list.filter((c) => c.id !== caseId));
      },
      error: (err) => this.apiError.set(parseApiError(err, 'ai.calibration.errors.loadFailed'))
    });
  }

  runCourseCalibration(): void {
    const cId = this.courseId();
    if (!cId || this.readOnly() || this.calibrating()) {
      return;
    }
    this.calibrating.set(true);
    this.apiError.set(null);
    this.successKey.set(null);

    this.aiService.runCourseCalibration(cId).subscribe({
      next: (res) => {
        this.latestCalibration.set(res);
        this.calibrating.set(false);
        this.successKey.set(
          res.passed
            ? 'ai.calibration.messages.coursePassed'
            : 'ai.calibration.messages.courseFailed'
        );
        this.loadAll();
      },
      error: (err) => {
        this.calibrating.set(false);
        this.apiError.set(parseApiError(err, 'ai.calibration.errors.runFailed'));
      }
    });
  }

  openResolve(appeal: AiAppealResponse): void {
    this.resolvingAppealId.set(appeal.id);
    this.resolveNote.set('');
    this.apiError.set(null);
    this.successKey.set(null);
  }

  submitAppealResolution(decision: 'APPROVE' | 'REJECT'): void {
    const cId = this.courseId();
    const appealId = this.resolvingAppealId();
    const note = this.resolveNote().trim();
    if (!cId || !appealId || this.readOnly() || this.resolving() || note.length < 3) {
      return;
    }

    this.resolving.set(true);
    this.apiError.set(null);

    this.aiService
      .resolveAppeal(cId, appealId, {
        decision,
        resolution_note: note,
        new_scores:
          decision === 'APPROVE'
            ? {
                autonomy: Number(this.overrideAutonomy()),
                clarity: Number(this.overrideClarity()),
                progression: Number(this.overrideProgression()),
                limits: Number(this.overrideLimits()),
                efficiency: Number(this.overrideEfficiency())
              }
            : null
      })
      .subscribe({
        next: () => {
          this.resolving.set(false);
          this.resolvingAppealId.set(null);
          this.successKey.set('ai.appeals.resolvedBanner');
          this.aiService.listAppeals(cId).subscribe({
            next: ({ items }) => this.appeals.set(items)
          });
        },
        error: (err) => {
          this.resolving.set(false);
          this.apiError.set(parseApiError(err, 'ai.appeals.errors.resolveFailed'));
        }
      });
  }

  ackIncident(incidentId: string): void {
    const cId = this.courseId();
    if (!cId) {
      return;
    }
    this.aiService.acknowledgeIncident(cId, incidentId).subscribe({
      next: (updated) => {
        this.incidents.update((list) =>
          list.map((item) => (item.id === updated.id ? updated : item))
        );
      },
      error: (err) => this.apiError.set(parseApiError(err, 'ai.incidents.errors.ackFailed'))
    });
  }

  retryEvaluation(evaluationId: string): void {
    if (this.retryingId()) {
      return;
    }
    this.retryingId.set(evaluationId);
    this.aiService.retryDeferredEvaluation(evaluationId).subscribe({
      next: () => {
        this.retryingId.set(null);
        this.successKey.set('ai.admin.messages.retrySuccess');
        this.aiService.listCoursePendingEvaluations(this.courseId()).subscribe({
          next: ({ items }) => this.pendingEvaluations.set(items)
        });
      },
      error: (err) => {
        this.retryingId.set(null);
        this.apiError.set(parseApiError(err, 'ai.admin.errors.retryFailed'));
      }
    });
  }
}
