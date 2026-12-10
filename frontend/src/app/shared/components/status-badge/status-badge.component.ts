import { Component, computed, input } from '@angular/core';
import { TranslatePipe } from '@ngx-translate/core';
import { CourseStatus } from '../../../core/models/academic.models';

@Component({
  selector: 'app-status-badge',
  standalone: true,
  imports: [TranslatePipe],
  template: `
    <span
      class="inline-flex items-center rounded-lg border px-2.5 py-0.5 text-xs font-medium"
      [class]="badgeClasses()"
    >
      {{ ('course.status.' + status()) | translate }}
    </span>
  `
})
export class StatusBadgeComponent {
  readonly status = input.required<CourseStatus>();

  readonly badgeClasses = computed(() => {
    switch (this.status()) {
      case 'ACTIVE':
        return 'border-rank-p90/40 bg-rank-p90/15 text-rank-p90';
      case 'ARCHIVED':
        return 'border-gamif-coins/40 bg-gamif-coins/15 text-gamif-coins';
      case 'DRAFT':
      default:
        return 'border-border bg-elevated text-ink-secondary';
    }
  });
}
