import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TranslatePipe } from '@ngx-translate/core';
import { Check, LucideAngularModule, Share2, X } from 'lucide-angular';
import { CourseView, SharedRoadmapView } from '../../core/models/academic.models';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-shared-roadmaps',
  standalone: true,
  imports: [FormsModule, TranslatePipe, LucideAngularModule],
  templateUrl: './shared-roadmaps.component.html'
})
export class SharedRoadmapsComponent implements OnInit {
  private readonly academic = inject(AcademicService);
  private readonly auth = inject(AuthService);

  readonly ShareIcon = Share2;
  readonly CheckIcon = Check;
  readonly RejectIcon = X;

  readonly isAdmin = computed(() => this.auth.userRole() === 'ADMIN');
  readonly items = signal<SharedRoadmapView[]>([]);
  readonly courses = signal<CourseView[]>([]);
  readonly sourceCourseId = signal('');
  readonly targetCourseId = signal('');
  readonly title = signal('');
  readonly description = signal('');
  readonly errorKey = signal<string | null>(null);
  readonly messageKey = signal<string | null>(null);

  ngOnInit(): void {
    this.reload();
    this.academic.listMyCourses().subscribe({
      next: (list) => {
        this.courses.set(list);
        if (list.length > 0) {
          this.sourceCourseId.set(list[0].id);
          this.targetCourseId.set(list[0].id);
        }
      }
    });
  }

  reload(): void {
    this.academic.listSharedRoadmaps(this.isAdmin()).subscribe({
      next: (res) => this.items.set(res.items ?? []),
      error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
    });
  }

  propose(): void {
    if (!this.sourceCourseId() || !this.title().trim()) return;
    this.errorKey.set(null);
    this.academic
      .proposeSharedRoadmap({
        sourceCourseId: this.sourceCourseId(),
        title: this.title().trim(),
        description: this.description().trim() || undefined
      })
      .subscribe({
        next: () => {
          this.title.set('');
          this.description.set('');
          this.messageKey.set('sharedRoadmaps.messages.proposed');
          this.reload();
        },
        error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
      });
  }

  moderate(item: SharedRoadmapView, decision: 'APPROVED' | 'REJECTED'): void {
    this.academic.moderateSharedRoadmap(item.id, { decision }).subscribe({
      next: () => {
        this.messageKey.set('sharedRoadmaps.messages.moderated');
        this.reload();
      },
      error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
    });
  }

  importTemplate(item: SharedRoadmapView): void {
    if (!this.targetCourseId()) return;
    this.academic.importSharedRoadmap(item.id, this.targetCourseId()).subscribe({
      next: () => this.messageKey.set('sharedRoadmaps.messages.imported'),
      error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
    });
  }
}
