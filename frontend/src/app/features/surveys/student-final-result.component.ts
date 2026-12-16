import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { Award, Lock, LucideAngularModule } from 'lucide-angular';
import { StudentFinalResultView } from '../../core/models/gamification.models';
import { GamificationService } from '../../core/services/gamification.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-student-final-result',
  standalone: true,
  imports: [DatePipe, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './student-final-result.component.html'
})
export class StudentFinalResultComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly gamificationService = inject(GamificationService);

  readonly AwardIcon = Award;
  readonly LockIcon = Lock;

  readonly courseId = signal('');
  readonly loading = signal(true);
  readonly result = signal<StudentFinalResultView | null>(null);
  readonly gateBlocked = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(id);
    if (id) {
      this.loadResult(id);
    }
  }

  loadResult(courseId: string): void {
    this.loading.set(true);
    this.gateBlocked.set(false);
    this.apiError.set(null);

    this.gamificationService.getMyClosure(courseId).subscribe({
      next: (view) => {
        this.result.set(view);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        const parsed = parseApiError(err, 'finalResult.errors.loadFailed');
        this.loading.set(false);
        if (parsed.code === 'SURVEY_GATE_REQUIRED') {
          this.gateBlocked.set(true);
        } else {
          this.apiError.set(parsed);
        }
      }
    });
  }
}
