import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { ArrowLeft, CheckCircle2, FileSearch, LucideAngularModule, ShieldAlert } from 'lucide-angular';
import {
  AiAuditSample,
  AiAuditTranscriptResponse,
  AppealDimensionScores,
  AuditCoverageSummary
} from '../../core/models/ai.models';
import { AiService } from '../../core/services/ai.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-course-ai-audit',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './course-ai-audit.component.html'
})
export class CourseAiAuditComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly aiService = inject(AiService);

  readonly ArrowLeftIcon = ArrowLeft;
  readonly FileSearchIcon = FileSearch;
  readonly CheckCircleIcon = CheckCircle2;
  readonly ShieldAlertIcon = ShieldAlert;

  courseId = '';
  readonly loading = signal(false);
  readonly error = signal<ParsedApiError | null>(null);
  readonly bannerKey = signal<string | null>(null);
  readonly coverage = signal<AuditCoverageSummary | null>(null);
  readonly samples = signal<AiAuditSample[]>([]);
  readonly selectedSample = signal<AiAuditSample | null>(null);
  readonly transcript = signal<AiAuditTranscriptResponse | null>(null);
  readonly loadingTranscript = signal(false);
  readonly saving = signal(false);

  readonly note = signal('');
  readonly overrideScores = signal<AppealDimensionScores>({
    autonomy: 75,
    clarity: 75,
    progression: 75,
    limits: 80,
    efficiency: 75
  });

  ngOnInit(): void {
    this.courseId = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.loadSamples();
  }

  loadSamples(): void {
    if (!this.courseId) {
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    this.aiService.listAuditSamples(this.courseId).subscribe({
      next: (res) => {
        this.coverage.set(res.coverage);
        this.samples.set(res.items);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.error.set(parseApiError(err, 'aiAudit.errors.loadFailed'));
        this.loading.set(false);
      }
    });
  }

  inspectSample(sample: AiAuditSample): void {
    this.selectedSample.set(sample);
    this.transcript.set(null);
    this.note.set('');
    this.bannerKey.set(null);
    this.error.set(null);
    if (sample.currentScores) {
      this.overrideScores.set({ ...sample.currentScores });
    }
    this.loadingTranscript.set(true);
    this.aiService.getAuditSampleTranscript(this.courseId, sample.id).subscribe({
      next: (res) => {
        this.transcript.set(res);
        this.loadingTranscript.set(false);
      },
      error: (err: unknown) => {
        this.error.set(parseApiError(err, 'aiAudit.errors.transcriptFailed'));
        this.loadingTranscript.set(false);
      }
    });
  }

  updateDimension(dim: keyof AppealDimensionScores, value: number): void {
    const current = this.overrideScores();
    this.overrideScores.set({ ...current, [dim]: Math.max(0, Math.min(100, Number(value) || 0)) });
  }

  confirmSample(): void {
    this.submitReview('CONFIRM');
  }

  overrideSample(): void {
    this.submitReview('OVERRIDE');
  }

  private submitReview(decision: 'CONFIRM' | 'OVERRIDE'): void {
    const sample = this.selectedSample();
    if (!sample || this.saving()) {
      return;
    }
    const cleanNote = this.note().trim();
    if (cleanNote.length < 3) {
      this.error.set({
        code: 'AUDIT_NOTE_REQUIRED',
        i18nKey: 'aiAudit.errors.noteRequired',
        serverMessage: null,
        correlationId: null
      });
      return;
    }

    this.saving.set(true);
    this.error.set(null);
    this.bannerKey.set(null);

    this.aiService
      .reviewAuditSample(this.courseId, sample.id, {
        decision,
        note: cleanNote,
        newScores: decision === 'OVERRIDE' ? this.overrideScores() : null
      })
      .subscribe({
        next: (updated) => {
          this.saving.set(false);
          this.selectedSample.set(updated);
          this.samples.update((list) => list.map((item) => (item.id === updated.id ? updated : item)));
          this.bannerKey.set(
            decision === 'CONFIRM' ? 'aiAudit.messages.confirmed' : 'aiAudit.messages.overridden'
          );
        },
        error: (err: unknown) => {
          this.saving.set(false);
          this.error.set(parseApiError(err, 'aiAudit.errors.reviewFailed'));
        }
      });
  }
}
