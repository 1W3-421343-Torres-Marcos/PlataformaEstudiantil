import { DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TranslatePipe } from '@ngx-translate/core';
import { BarChart3, Lock, LucideAngularModule, Plus, RefreshCw } from 'lucide-angular';
import { AdminKpisView } from '../../core/models/engagement.models';
import { EngagementService } from '../../core/services/engagement.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-admin-kpis',
  standalone: true,
  imports: [DecimalPipe, FormsModule, TranslatePipe, LucideAngularModule],
  templateUrl: './admin-kpis.component.html'
})
export class AdminKpisComponent implements OnInit {
  private readonly engagementService = inject(EngagementService);

  readonly BarChartIcon = BarChart3;
  readonly LockIcon = Lock;
  readonly RefreshIcon = RefreshCw;
  readonly PlusIcon = Plus;

  readonly periodFilter = signal('');
  readonly loading = signal(true);
  readonly kpis = signal<AdminKpisView | null>(null);
  readonly apiError = signal<ParsedApiError | null>(null);

  readonly newPeriodCode = signal('');
  readonly newPeriodTitle = signal('');
  readonly periodCreatedKey = signal<string | null>(null);

  ngOnInit(): void {
    this.loadAdminKpis();
  }

  loadAdminKpis(): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.engagementService.getAdminKpis(this.periodFilter()).subscribe({
      next: (view) => {
        this.kpis.set(view);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.loading.set(false);
        this.apiError.set(parseApiError(err, 'kpis.errors.loadFailed'));
      }
    });
  }

  createPlatformPeriod(): void {
    if (!this.newPeriodCode().trim() || !this.newPeriodTitle().trim()) {
      return;
    }
    this.apiError.set(null);
    this.periodCreatedKey.set(null);

    this.engagementService
      .createPlatformSurveyPeriod({
        targetScopeId: this.newPeriodCode().trim(),
        title: this.newPeriodTitle().trim()
      })
      .subscribe({
        next: () => {
          this.periodFilter.set(this.newPeriodCode().trim());
          this.newPeriodCode.set('');
          this.newPeriodTitle.set('');
          this.periodCreatedKey.set('kpis.admin.periodCreatedBanner');
          this.loadAdminKpis();
        },
        error: (err: unknown) => this.apiError.set(parseApiError(err, 'kpis.admin.createPeriodFailed'))
      });
  }
}
