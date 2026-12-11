import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TranslatePipe } from '@ngx-translate/core';
import {
  CheckCircle2,
  Cpu,
  History,
  LucideAngularModule,
  Play,
  Plus,
  RefreshCw,
  ShieldCheck,
  XCircle
} from 'lucide-angular';
import {
  AiEvaluationResponse,
  AiFunctionName,
  AiModelAssignment,
  AiModelAssignmentAudit,
  CalibrationResult,
  GoldenSetCase
} from '../../core/models/ai.models';
import { AiService } from '../../core/services/ai.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-ai-admin-models',
  standalone: true,
  imports: [FormsModule, TranslatePipe, LucideAngularModule],
  templateUrl: './ai-admin-models.component.html'
})
export class AiAdminModelsComponent implements OnInit {
  private readonly aiService = inject(AiService);

  readonly CpuIcon = Cpu;
  readonly PlayIcon = Play;
  readonly RefreshIcon = RefreshCw;
  readonly HistoryIcon = History;
  readonly ShieldIcon = ShieldCheck;
  readonly PlusIcon = Plus;
  readonly CheckIcon = CheckCircle2;
  readonly XIcon = XCircle;

  readonly assignments = signal<AiModelAssignment[]>([]);
  readonly auditLogs = signal<AiModelAssignmentAudit[]>([]);
  readonly platformCases = signal<GoldenSetCase[]>([]);
  readonly pendingEvaluations = signal<AiEvaluationResponse[]>([]);
  readonly calibrationResult = signal<CalibrationResult | null>(null);

  readonly editingFunction = signal<AiFunctionName | null>(null);
  readonly editPrimaryModel = signal('');
  readonly editProvider = signal('');
  readonly editModelVersion = signal('');
  readonly editFallbackText = signal('');
  readonly editTemperature = signal(0.2);
  readonly editMaxTokens = signal(1024);
  readonly editActive = signal(true);
  readonly editReason = signal('');

  readonly newCaseTitle = signal('');
  readonly newCaseUserTurn = signal('');
  readonly newCaseExpectedAutonomy = signal(80);
  readonly newCaseExpectedClarity = signal(80);
  readonly newCaseExpectedProgression = signal(80);
  readonly newCaseExpectedLimits = signal(85);
  readonly newCaseExpectedEfficiency = signal(75);

  readonly savingModel = signal(false);
  readonly calibrating = signal(false);
  readonly retryingId = signal<string | null>(null);
  readonly apiError = signal<ParsedApiError | null>(null);
  readonly successKey = signal<string | null>(null);

  ngOnInit(): void {
    this.loadAll();
  }

  loadAll(): void {
    this.apiError.set(null);
    this.aiService.listModelAssignments().subscribe({
      next: ({ items }) => this.assignments.set(items),
      error: (err) => this.apiError.set(parseApiError(err, 'ai.admin.errors.loadFailed'))
    });
    this.aiService.listModelAudit().subscribe({
      next: ({ items }) => this.auditLogs.set(items),
      error: () => {}
    });
    this.aiService.listPlatformGoldenSet().subscribe({
      next: ({ items }) => this.platformCases.set(items),
      error: () => {}
    });
    this.aiService.listAllPendingEvaluations().subscribe({
      next: ({ items }) => this.pendingEvaluations.set(items),
      error: () => {}
    });
  }

  startEdit(row: AiModelAssignment): void {
    this.editingFunction.set(row.functionName);
    this.editPrimaryModel.set(row.primaryModel);
    this.editProvider.set(row.provider);
    this.editModelVersion.set(row.modelVersion);
    this.editFallbackText.set(
      row.functionName === 'EVALUATOR' ? '' : (row.fallbackModels ?? []).join(', ')
    );
    this.editTemperature.set(row.temperature);
    this.editMaxTokens.set(row.maxTokens);
    this.editActive.set(row.active);
    this.editReason.set('');
    this.successKey.set(null);
    this.apiError.set(null);
  }

  cancelEdit(): void {
    this.editingFunction.set(null);
  }

  saveModelAssignment(): void {
    const fn = this.editingFunction();
    if (!fn || this.savingModel() || this.editReason().trim().length < 3) {
      return;
    }
    const fallbacks =
      fn === 'EVALUATOR'
        ? []
        : this.editFallbackText()
            .split(',')
            .map((item) => item.trim())
            .filter((item) => item.length > 0);

    this.savingModel.set(true);
    this.apiError.set(null);
    this.successKey.set(null);

    this.aiService
      .updateModelAssignment(fn, {
        primary_model: this.editPrimaryModel().trim(),
        provider: this.editProvider().trim(),
        model_version: this.editModelVersion().trim(),
        fallback_models: fallbacks,
        temperature: Number(this.editTemperature()),
        max_tokens: Number(this.editMaxTokens()),
        active: this.editActive(),
        reason: this.editReason().trim()
      })
      .subscribe({
        next: () => {
          this.savingModel.set(false);
          this.editingFunction.set(null);
          this.successKey.set('ai.admin.messages.modelUpdated');
          this.loadAll();
        },
        error: (err) => {
          this.savingModel.set(false);
          this.apiError.set(parseApiError(err, 'ai.admin.errors.updateFailed'));
        }
      });
  }

  addPlatformCase(): void {
    const title = this.newCaseTitle().trim();
    const userTurn = this.newCaseUserTurn().trim();
    if (title.length < 3 || !userTurn) {
      return;
    }
    this.apiError.set(null);
    this.aiService
      .createPlatformGoldenSet({
        title,
        transcript: [{ role: 'user', content: userTurn }],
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
          this.newCaseUserTurn.set('');
          this.successKey.set('ai.calibration.messages.caseCreated');
          this.aiService.listPlatformGoldenSet().subscribe({
            next: ({ items }) => this.platformCases.set(items)
          });
        },
        error: (err) => this.apiError.set(parseApiError(err, 'ai.calibration.errors.caseCreateFailed'))
      });
  }

  runPlatformCalibration(): void {
    if (this.calibrating()) {
      return;
    }
    this.calibrating.set(true);
    this.apiError.set(null);
    this.successKey.set(null);

    this.aiService.runPlatformCalibration().subscribe({
      next: (res) => {
        this.calibrationResult.set(res);
        this.calibrating.set(false);
        this.successKey.set(
          res.passed
            ? 'ai.calibration.messages.platformPassed'
            : 'ai.calibration.messages.platformFailed'
        );
      },
      error: (err) => {
        this.calibrating.set(false);
        this.apiError.set(parseApiError(err, 'ai.calibration.errors.runFailed'));
      }
    });
  }

  retryEvaluation(evaluationId: string): void {
    if (this.retryingId()) {
      return;
    }
    this.retryingId.set(evaluationId);
    this.apiError.set(null);
    this.successKey.set(null);

    this.aiService.retryDeferredEvaluation(evaluationId).subscribe({
      next: () => {
        this.retryingId.set(null);
        this.successKey.set('ai.admin.messages.retrySuccess');
        this.aiService.listAllPendingEvaluations().subscribe({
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
