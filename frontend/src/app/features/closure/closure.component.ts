import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  CheckCircle2,
  ClipboardCheck,
  Download,
  LucideAngularModule,
  RefreshCw,
  SlidersHorizontal
} from 'lucide-angular';
import {
  CourseClosureOverviewView,
  FinalAcademicStatus
} from '../../core/models/gamification.models';
import { GamificationService } from '../../core/services/gamification.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

const FINAL_STATUSES: FinalAcademicStatus[] = [
  'PROMOCIONADO',
  'REGULAR',
  'NO_REGULAR',
  'ABANDONO'
];

@Component({
  selector: 'app-closure',
  standalone: true,
  imports: [FormsModule, TranslatePipe, LucideAngularModule],
  templateUrl: './closure.component.html'
})
export class ClosureComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly gamificationService = inject(GamificationService);

  readonly ClosureIcon = ClipboardCheck;
  readonly DownloadIcon = Download;
  readonly CheckIcon = CheckCircle2;
  readonly RefreshIcon = RefreshCw;
  readonly LevelsIcon = SlidersHorizontal;
  readonly finalStatuses = FINAL_STATUSES;

  readonly courseId = signal<string>('');
  readonly overview = signal<CourseClosureOverviewView | null>(null);
  readonly gradeSelections = signal<Record<string, FinalAcademicStatus | ''>>({});
  readonly levelsInput = signal<string>('');
  readonly levelsCustom = signal<boolean>(false);

  readonly loading = signal(false);
  readonly savingClosure = signal(false);
  readonly savingLevels = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);
  readonly actionSuccessKey = signal<string | null>(null);

  readonly readOnly = computed(() => this.overview()?.courseStatus === 'ARCHIVED');

  ngOnInit(): void {
    this.route.paramMap.subscribe((params) => {
      const id = params.get('courseId') ?? '';
      this.courseId.set(id);
      if (id) {
        this.loadData();
      }
    });
  }

  loadData(): void {
    const id = this.courseId();
    if (!id) {
      return;
    }
    this.loading.set(true);
    this.apiError.set(null);

    this.gamificationService.getClosureOverview(id).subscribe({
      next: (data) => {
        this.overview.set(data);
        const initial: Record<string, FinalAcademicStatus | ''> = {};
        for (const row of data.students) {
          initial[row.studentUserId] = row.finalAcademicStatus ?? '';
        }
        this.gradeSelections.set(initial);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'closure.errors.loadFailed'));
        this.loading.set(false);
      }
    });

    this.gamificationService.getCourseLevels(id).subscribe({
      next: (levels) => {
        this.levelsInput.set(levels.thresholds.join(', '));
        this.levelsCustom.set(levels.custom);
      }
    });
  }

  setStudentGrade(studentUserId: string, status: FinalAcademicStatus | ''): void {
    this.gradeSelections.update((prev) => ({ ...prev, [studentUserId]: status }));
  }

  applySuggestedToPending(): void {
    const data = this.overview();
    if (!data || this.readOnly()) {
      return;
    }
    const next = { ...this.gradeSelections() };
    for (const row of data.students) {
      if (!next[row.studentUserId]) {
        next[row.studentUserId] = row.suggestedStatus;
      }
    }
    this.gradeSelections.set(next);
  }

  confirmClosure(): void {
    const data = this.overview();
    if (!data || this.readOnly()) {
      return;
    }
    this.apiError.set(null);
    this.actionSuccessKey.set(null);

    const selections = this.gradeSelections();
    const grades = data.students
      .map((row) => ({
        studentUserId: row.studentUserId,
        finalAcademicStatus: selections[row.studentUserId]
      }))
      .filter(
        (g): g is { studentUserId: string; finalAcademicStatus: FinalAcademicStatus } =>
          Boolean(g.finalAcademicStatus)
      );

    this.savingClosure.set(true);
    this.gamificationService.confirmClosure(data.courseId, grades).subscribe({
      next: (updated) => {
        this.overview.set(updated);
        this.savingClosure.set(false);
        this.actionSuccessKey.set('closure.messages.confirmedSuccess');
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'closure.errors.confirmFailed'));
        this.savingClosure.set(false);
      }
    });
  }

  saveCustomLevels(): void {
    const id = this.courseId();
    if (!id || this.readOnly()) {
      return;
    }
    this.apiError.set(null);
    this.actionSuccessKey.set(null);

    const parsed = this.levelsInput()
      .split(',')
      .map((part) => Number(part.trim()))
      .filter((num) => Number.isInteger(num));

    this.savingLevels.set(true);
    this.gamificationService.updateCourseLevels(id, parsed).subscribe({
      next: (updated) => {
        this.levelsInput.set(updated.thresholds.join(', '));
        this.levelsCustom.set(updated.custom);
        this.savingLevels.set(false);
        this.actionSuccessKey.set('closure.messages.levelsUpdated');
        this.loadData();
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'closure.errors.levelsFailed'));
        this.savingLevels.set(false);
      }
    });
  }

  downloadCsv(): void {
    const id = this.courseId();
    if (!id) {
      return;
    }
    this.gamificationService.exportClosureCsv(id).subscribe({
      next: (blob) => this.triggerDownload(blob, `closure-${id}.csv`),
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'closure.errors.exportFailed'))
    });
  }

  downloadJson(): void {
    const id = this.courseId();
    if (!id) {
      return;
    }
    this.gamificationService.exportClosureJson(id).subscribe({
      next: (payload) => {
        const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' });
        this.triggerDownload(blob, `closure-${id}.json`);
      },
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'closure.errors.exportFailed'))
    });
  }

  private triggerDownload(blob: Blob, filename: string): void {
    if (typeof URL === 'undefined' || typeof document === 'undefined') {
      return;
    }
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    URL.revokeObjectURL(url);
  }
}
