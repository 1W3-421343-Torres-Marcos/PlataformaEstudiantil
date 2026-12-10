import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { LucideAngularModule, RefreshCw, Trophy } from 'lucide-angular';
import { CourseRankingView } from '../../core/models/gamification.models';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { GamificationService } from '../../core/services/gamification.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';
import { RankingTableComponent } from '../../shared/components/ranking-table/ranking-table.component';

interface CourseSelectorItem {
  id: string;
  label: string;
}

@Component({
  selector: 'app-ranking',
  standalone: true,
  imports: [FormsModule, TranslatePipe, LucideAngularModule, RankingTableComponent],
  templateUrl: './ranking.component.html'
})
export class RankingComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly authService = inject(AuthService);
  private readonly academicService = inject(AcademicService);
  private readonly gamificationService = inject(GamificationService);

  readonly TrophyIcon = Trophy;
  readonly RefreshIcon = RefreshCw;

  readonly isManager = computed(() => {
    const role = this.authService.userRole();
    return role === 'ADMIN' || role === 'PROFESOR';
  });

  readonly courseId = signal<string>('');
  readonly availableCourses = signal<CourseSelectorItem[]>([]);
  readonly ranking = signal<CourseRankingView | null>(null);
  readonly loading = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);

  ngOnInit(): void {
    this.route.paramMap.subscribe((params) => {
      const routeCourseId = params.get('courseId') ?? this.authService.activeCourse()?.id ?? '';
      if (routeCourseId) {
        this.courseId.set(routeCourseId);
        this.loadRanking(routeCourseId);
      }
      this.loadAvailableCourses(routeCourseId);
    });
  }

  selectCourse(id: string): void {
    this.courseId.set(id);
    if (id) {
      this.loadRanking(id);
    }
  }

  loadRanking(id = this.courseId()): void {
    if (!id) {
      return;
    }
    this.loading.set(true);
    this.apiError.set(null);
    this.gamificationService.getCourseRanking(id).subscribe({
      next: (data) => {
        this.ranking.set(data);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.ranking.set(null);
        this.apiError.set(parseApiError(err, 'ranking.errors.loadFailed'));
        this.loading.set(false);
      }
    });
  }

  private loadAvailableCourses(preferredId: string): void {
    if (this.isManager()) {
      this.academicService.listMyCourses().subscribe({
        next: (list) => {
          const items = list.map((c) => ({ id: c.id, label: c.title }));
          this.availableCourses.set(items);
          if (!preferredId && items.length > 0) {
            this.selectCourse(items[0].id);
          }
        }
      });
      return;
    }

    this.academicService.listMyEnrollments().subscribe({
      next: (list) => {
        const items = list
          .filter((e) => e.enrollmentStatus === 'VALIDATED' || e.enrollmentStatus === 'EXCEPTION_GRANTED')
          .map((e) => ({ id: e.courseId, label: e.courseTitle }));
        this.availableCourses.set(items);
        if (!preferredId && items.length > 0) {
          this.selectCourse(items[0].id);
        }
      }
    });
  }
}
