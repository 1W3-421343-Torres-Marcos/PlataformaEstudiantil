import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { CheckCircle2, FileText, LucideAngularModule, Plus, Presentation, Trash2, Video } from 'lucide-angular';
import { AdditionalTourFormat, CourseAdditionalTourView } from '../../core/models/academic.models';
import { AuthService } from '../../core/services/auth.service';
import { GuidedTourService } from '../../core/services/guided-tour.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-course-tours',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './course-tours.component.html'
})
export class CourseToursComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly tourService = inject(GuidedTourService);
  private readonly authService = inject(AuthService);

  readonly CheckIcon = CheckCircle2;
  readonly TextIcon = FileText;
  readonly VideoIcon = Video;
  readonly SlidesIcon = Presentation;
  readonly PlusIcon = Plus;
  readonly TrashIcon = Trash2;

  readonly courseId = signal('');
  readonly tours = signal<CourseAdditionalTourView[]>([]);
  readonly loading = signal(true);
  readonly saving = signal(false);
  readonly error = signal<ParsedApiError | null>(null);

  readonly title = signal('');
  readonly description = signal('');
  readonly format = signal<AdditionalTourFormat>('TEXT');
  readonly contentBody = signal('');
  readonly mediaUrl = signal('');

  readonly isManager = computed(() => {
    const role = this.authService.userRole();
    return role === 'ADMIN' || role === 'PROFESOR';
  });

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(id);
    this.loadTours();
  }

  loadTours(): void {
    if (!this.courseId()) {
      return;
    }
    this.loading.set(true);
    this.tourService.listCourseTours(this.courseId()).subscribe({
      next: (list) => {
        this.tours.set(list);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        this.error.set(parseApiError(err));
      }
    });
  }

  createTour(): void {
    if (!this.title().trim()) {
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    this.tourService
      .createCourseTour(this.courseId(), {
        title: this.title().trim(),
        description: this.description().trim(),
        format: this.format(),
        contentBody: this.format() === 'TEXT' ? this.contentBody().trim() : null,
        mediaUrl: this.format() !== 'TEXT' ? this.mediaUrl().trim() : null,
        orderIndex: this.tours().length
      })
      .subscribe({
        next: () => {
          this.title.set('');
          this.description.set('');
          this.contentBody.set('');
          this.mediaUrl.set('');
          this.saving.set(false);
          this.loadTours();
        },
        error: (err) => {
          this.saving.set(false);
          this.error.set(parseApiError(err));
        }
      });
  }

  markCompleted(tourId: string): void {
    this.tourService.completeCourseTour(this.courseId(), tourId).subscribe({
      next: () => this.loadTours(),
      error: (err) => this.error.set(parseApiError(err))
    });
  }

  removeTour(tourId: string): void {
    this.tourService.deleteCourseTour(this.courseId(), tourId).subscribe({
      next: () => this.loadTours(),
      error: (err) => this.error.set(parseApiError(err))
    });
  }
}
