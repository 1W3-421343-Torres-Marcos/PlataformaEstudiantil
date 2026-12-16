import { DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { BarChart3, Lock, LucideAngularModule, RefreshCw, Save } from 'lucide-angular';
import { CourseKpisView, NotificationTemplateView } from '../../core/models/engagement.models';
import { EngagementService } from '../../core/services/engagement.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-course-kpis',
  standalone: true,
  imports: [DecimalPipe, FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './course-kpis.component.html'
})
export class CourseKpisComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly engagementService = inject(EngagementService);

  readonly BarChartIcon = BarChart3;
  readonly LockIcon = Lock;
  readonly RefreshIcon = RefreshCw;
  readonly SaveIcon = Save;

  readonly courseId = signal('');
  readonly loading = signal(true);
  readonly kpis = signal<CourseKpisView | null>(null);
  readonly templates = signal<NotificationTemplateView[]>([]);
  readonly editingEventType = signal<string | null>(null);
  readonly editTitleTemplate = signal('');
  readonly editBodyTemplate = signal('');
  readonly editEnabled = signal(true);
  readonly templateSavedKey = signal<string | null>(null);
  readonly apiError = signal<ParsedApiError | null>(null);

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(id);
    if (id) {
      this.loadAll(id);
    }
  }

  loadAll(courseId: string): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.engagementService.getCourseKpis(courseId).subscribe({
      next: (view) => {
        this.kpis.set(view);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.loading.set(false);
        this.apiError.set(parseApiError(err, 'kpis.errors.loadFailed'));
      }
    });

    this.engagementService.listCourseTemplates(courseId).subscribe({
      next: (list) => this.templates.set(list),
      error: () => {
        // Silencioso si no corresponde cargar plantillas
      }
    });
  }

  startEdit(tpl: NotificationTemplateView): void {
    this.editingEventType.set(tpl.eventType);
    this.editTitleTemplate.set(tpl.titleTemplate);
    this.editBodyTemplate.set(tpl.bodyTemplate);
    this.editEnabled.set(tpl.enabled);
    this.templateSavedKey.set(null);
  }

  saveTemplate(): void {
    const eventType = this.editingEventType();
    if (!eventType) {
      return;
    }
    this.apiError.set(null);
    this.engagementService
      .upsertCourseTemplate(this.courseId(), eventType, {
        titleTemplate: this.editTitleTemplate().trim(),
        bodyTemplate: this.editBodyTemplate().trim(),
        enabled: this.editEnabled()
      })
      .subscribe({
        next: (updated) => {
          this.templates.update((list) =>
            list.map((item) => (item.eventType === eventType ? updated : item))
          );
          this.editingEventType.set(null);
          this.templateSavedKey.set('kpis.templates.savedBanner');
        },
        error: (err: unknown) => this.apiError.set(parseApiError(err, 'kpis.templates.saveFailed'))
      });
  }
}
