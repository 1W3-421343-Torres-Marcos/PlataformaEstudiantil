import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { ArrowLeft, Clock, LucideAngularModule } from 'lucide-angular';
import { ExamView } from '../../core/models/academic.models';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-exam-room',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './exam-room.component.html'
})
export class ExamRoomComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly academic = inject(AcademicService);
  private readonly auth = inject(AuthService);

  readonly ClockIcon = Clock;
  readonly BackIcon = ArrowLeft;

  readonly courseId = signal('');
  readonly isStaff = computed(() => {
    const r = this.auth.userRole();
    return r === 'ADMIN' || r === 'PROFESOR';
  });
  readonly exams = signal<ExamView[]>([]);
  readonly nowMs = signal(Date.now());
  readonly newTitle = signal('');
  readonly newStartsAt = signal('');
  readonly newEndsAt = signal('');
  readonly errorKey = signal<string | null>(null);
  private timer: ReturnType<typeof setInterval> | null = null;

  ngOnInit(): void {
    const cid = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(cid);
    if (cid) this.reload();
    this.timer = setInterval(() => this.nowMs.set(Date.now()), 1000);
  }

  ngOnDestroy(): void {
    if (this.timer) clearInterval(this.timer);
  }

  reload(): void {
    this.academic.listCourseExams(this.courseId()).subscribe({
      next: (res) => this.exams.set(res.items ?? []),
      error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
    });
  }

  createExam(): void {
    if (!this.newTitle().trim() || !this.newStartsAt() || !this.newEndsAt()) return;
    this.errorKey.set(null);
    this.academic
      .createCourseExam(this.courseId(), {
        title: this.newTitle().trim(),
        startsAt: new Date(this.newStartsAt()).toISOString(),
        endsAt: new Date(this.newEndsAt()).toISOString(),
        challengeIds: []
      })
      .subscribe({
        next: () => {
          this.newTitle.set('');
          this.newStartsAt.set('');
          this.newEndsAt.set('');
          this.reload();
        },
        error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
      });
  }

  remainingLabel(exam: ExamView): string {
    const target = exam.windowStatus === 'UPCOMING' ? Date.parse(exam.startsAt) : Date.parse(exam.endsAt);
    const diff = Math.max(0, Math.floor((target - this.nowMs()) / 1000));
    const m = Math.floor(diff / 60);
    const s = diff % 60;
    return `${m}m ${s.toString().padStart(2, '0')}s`;
  }
}
