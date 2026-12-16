import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  Archive,
  Award,
  BarChart3,
  BookOpen,
  ClipboardCheck,
  Coins,
  LucideAngularModule,
  Play,
  Plus,
  RefreshCw,
  Route,
  ShieldCheck,
  Trophy,
  Users
} from 'lucide-angular';
import {
  CourseStatus,
  CourseTemplateView,
  CourseView,
  EnrollmentView,
  StudentCourseEnrollmentView
} from '../../core/models/academic.models';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';
import { StatusBadgeComponent } from '../../shared/components/status-badge/status-badge.component';

@Component({
  selector: 'app-courses',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule, StatusBadgeComponent],
  templateUrl: './courses.component.html'
})
export class CoursesComponent implements OnInit {
  private readonly academicService = inject(AcademicService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);

  readonly BookIcon = BookOpen;
  readonly PlusIcon = Plus;
  readonly PlayIcon = Play;
  readonly ArchiveIcon = Archive;
  readonly RefreshIcon = RefreshCw;
  readonly UsersIcon = Users;
  readonly RouteIcon = Route;
  readonly TrophyIcon = Trophy;
  readonly ClosureIcon = ClipboardCheck;
  readonly AiIcon = ShieldCheck;
  readonly CoinsIcon = Coins;
  readonly BarChartIcon = BarChart3;
  readonly AwardIcon = Award;

  readonly isManager = computed(() => {
    const role = this.authService.userRole();
    return role === 'ADMIN' || role === 'PROFESOR';
  });

  readonly templates = signal<CourseTemplateView[]>([]);
  readonly courses = signal<CourseView[]>([]);
  readonly loading = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);

  readonly newTitle = signal('');
  readonly newCode = signal('');
  readonly newDescription = signal('');
  readonly selectedTemplateCode = signal('');

  readonly inviteCodeInput = signal('');
  readonly joinResult = signal<EnrollmentView | null>(null);
  readonly myEnrollments = signal<StudentCourseEnrollmentView[]>([]);

  ngOnInit(): void {
    if (this.isManager()) {
      this.loadManagerData();
    } else {
      this.loadStudentEnrollments();
    }
  }

  loadStudentEnrollments(): void {
    this.loading.set(true);
    this.apiError.set(null);
    this.academicService.listMyEnrollments().subscribe({
      next: (list) => {
        this.myEnrollments.set(list);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'courses.errors.loadFailed'));
        this.loading.set(false);
      }
    });
  }

  loadManagerData(): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.academicService.listTemplates().subscribe({
      next: (list) => this.templates.set(list),
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'courses.errors.loadFailed'))
    });

    this.academicService.listMyCourses().subscribe({
      next: (list) => {
        this.courses.set(list);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'courses.errors.loadFailed'));
        this.loading.set(false);
      }
    });
  }

  createCourse(): void {
    this.apiError.set(null);
    const tpl = this.selectedTemplateCode().trim();
    const request$ = tpl
      ? this.academicService.createCourseFromTemplate({
          templateCode: tpl,
          code: this.newCode().trim() || undefined,
          title: this.newTitle().trim() || undefined,
          description: this.newDescription().trim() || undefined
        })
      : this.academicService.createCourse({
          code: this.newCode().trim() || undefined,
          title: this.newTitle().trim(),
          description: this.newDescription().trim() || undefined
        });

    request$.subscribe({
      next: (created) => {
        this.courses.update((list) => [created, ...list]);
        this.newTitle.set('');
        this.newCode.set('');
        this.newDescription.set('');
        this.selectedTemplateCode.set('');
        this.selectCourse(created);
      },
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'courses.errors.createFailed'))
    });
  }

  activateCourse(course: CourseView): void {
    this.apiError.set(null);
    this.academicService.activateCourse(course.id).subscribe({
      next: (updated) => {
        this.replaceCourse(updated);
      },
      error: (err: unknown) =>
        this.apiError.set(parseApiError(err, 'courses.errors.activateBlocked'))
    });
  }

  archiveCourse(course: CourseView): void {
    this.apiError.set(null);
    this.academicService.archiveCourse(course.id).subscribe({
      next: (updated) => {
        this.replaceCourse(updated);
      },
      error: (err: unknown) =>
        this.apiError.set(parseApiError(err, 'courses.errors.archiveBlocked'))
    });
  }

  regenerateInviteCode(course: CourseView): void {
    this.apiError.set(null);
    this.academicService.regenerateInviteCode(course.id).subscribe({
      next: (res) => {
        this.courses.update((list) =>
          list.map((c) => (c.id === course.id ? { ...c, inviteCode: res.inviteCode } : c))
        );
      },
      error: (err: unknown) =>
        this.apiError.set(parseApiError(err, 'courses.errors.inviteFailed'))
    });
  }

  joinCourse(): void {
    this.apiError.set(null);
    this.joinResult.set(null);

    this.academicService.joinCourse(this.inviteCodeInput().trim()).subscribe({
      next: (enrollment) => {
        this.joinResult.set(enrollment);
        this.loadStudentEnrollments();
      },
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'courses.errors.joinFailed'))
    });
  }

  openStudentRoadmap(courseId: string, title = courseId, status: CourseStatus = 'ACTIVE'): void {
    this.authService.setActiveCourse({
      id: courseId,
      title,
      status
    });
    void this.router.navigate(['/courses', courseId, 'roadmap']);
  }

  selectCourse(course: CourseView): void {
    this.authService.setActiveCourse({
      id: course.id,
      title: course.title,
      status: course.status
    });
  }

  private replaceCourse(updated: CourseView): void {
    this.courses.update((list) => list.map((c) => (c.id === updated.id ? updated : c)));
    if (this.authService.activeCourse()?.id === updated.id) {
      this.selectCourse(updated);
    }
  }
}
