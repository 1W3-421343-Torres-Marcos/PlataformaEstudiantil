import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  ArrowLeft,
  Check,
  FileUp,
  LucideAngularModule,
  ShieldAlert,
  Trash2,
  UserPlus,
  Users
} from 'lucide-angular';
import {
  CourseView,
  CsvImportReport,
  EnrollmentView,
  RosterEntryView
} from '../../core/models/academic.models';
import { AcademicService } from '../../core/services/academic.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';
import { StatusBadgeComponent } from '../../shared/components/status-badge/status-badge.component';

@Component({
  selector: 'app-roster',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule, StatusBadgeComponent],
  templateUrl: './roster.component.html'
})
export class RosterComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly academicService = inject(AcademicService);

  readonly UsersIcon = Users;
  readonly BackIcon = ArrowLeft;
  readonly AddIcon = UserPlus;
  readonly TrashIcon = Trash2;
  readonly UploadIcon = FileUp;
  readonly CheckIcon = Check;
  readonly ExceptionIcon = ShieldAlert;

  readonly courseId = signal('');
  readonly course = signal<CourseView | null>(null);
  readonly readOnly = computed(() => this.course()?.status === 'ARCHIVED');

  readonly roster = signal<RosterEntryView[]>([]);
  readonly pendingEnrollments = signal<EnrollmentView[]>([]);
  readonly importReport = signal<CsvImportReport | null>(null);
  readonly apiError = signal<ParsedApiError | null>(null);

  readonly newLegajo = signal('');
  readonly newEmail = signal('');
  readonly csvText = signal('');
  readonly exceptionReasons = signal<Record<string, string>>({});

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(id);
    if (id) {
      this.loadAll();
    }
  }

  loadAll(): void {
    const id = this.courseId();
    this.apiError.set(null);

    this.academicService.listMyCourses().subscribe({
      next: (list) => {
        const match = list.find((c) => c.id === id) ?? null;
        this.course.set(match);
      },
      error: () => {
        // Ignorar si no está disponible; los endpoints de padrón validan permisos
      }
    });

    this.academicService.listRoster(id).subscribe({
      next: (entries) => this.roster.set(entries),
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'roster.errors.loadFailed'))
    });

    this.academicService.listPendingEnrollments(id).subscribe({
      next: (pending) => this.pendingEnrollments.set(pending),
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'roster.errors.loadFailed'))
    });
  }

  addEntry(): void {
    if (this.readOnly()) {
      return;
    }
    this.apiError.set(null);
    this.academicService
      .addRosterEntry(this.courseId(), {
        legajo: this.newLegajo().trim(),
        email: this.newEmail().trim()
      })
      .subscribe({
        next: (entry) => {
          this.roster.update((list) => [...list, entry]);
          this.newLegajo.set('');
          this.newEmail.set('');
          this.refreshPending();
        },
        error: (err: unknown) => this.apiError.set(parseApiError(err, 'roster.errors.addFailed'))
      });
  }

  deactivateEntry(entryId: string): void {
    if (this.readOnly()) {
      return;
    }
    this.apiError.set(null);
    this.academicService.deactivateRosterEntry(this.courseId(), entryId).subscribe({
      next: () => {
        this.roster.update((list) => list.filter((e) => e.id !== entryId));
      },
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'roster.errors.deleteFailed'))
    });
  }

  onCsvFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file || this.readOnly()) {
      return;
    }
    this.apiError.set(null);
    this.academicService.importRosterCsvFile(this.courseId(), file).subscribe({
      next: (report) => {
        this.importReport.set(report);
        this.loadAll();
        input.value = '';
      },
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'roster.errors.importFailed'))
    });
  }

  importCsvFromText(): void {
    if (this.readOnly() || !this.csvText().trim()) {
      return;
    }
    this.apiError.set(null);
    this.academicService.importRosterCsvText(this.courseId(), this.csvText()).subscribe({
      next: (report) => {
        this.importReport.set(report);
        this.csvText.set('');
        this.loadAll();
      },
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'roster.errors.importFailed'))
    });
  }

  approvePending(enrollmentId: string): void {
    if (this.readOnly()) {
      return;
    }
    this.apiError.set(null);
    this.academicService.approvePendingViaRoster(this.courseId(), enrollmentId).subscribe({
      next: () => this.loadAll(),
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'roster.errors.approveFailed'))
    });
  }

  setExceptionReason(enrollmentId: string, reason: string): void {
    this.exceptionReasons.update((map) => ({ ...map, [enrollmentId]: reason }));
  }

  grantException(enrollmentId: string): void {
    if (this.readOnly()) {
      return;
    }
    const reason = (this.exceptionReasons()[enrollmentId] ?? '').trim();
    this.apiError.set(null);
    this.academicService.grantEnrollmentException(this.courseId(), enrollmentId, reason).subscribe({
      next: () => {
        this.pendingEnrollments.update((list) => list.filter((p) => p.id !== enrollmentId));
      },
      error: (err: unknown) =>
        this.apiError.set(parseApiError(err, 'roster.errors.exceptionFailed'))
    });
  }

  private refreshPending(): void {
    this.academicService.listPendingEnrollments(this.courseId()).subscribe({
      next: (pending) => this.pendingEnrollments.set(pending)
    });
  }
}
