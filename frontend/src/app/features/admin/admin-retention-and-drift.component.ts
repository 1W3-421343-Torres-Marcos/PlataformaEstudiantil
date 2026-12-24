import { HttpClient } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { TranslatePipe } from '@ngx-translate/core';
import { LucideAngularModule, ShieldAlert, ShieldCheck } from 'lucide-angular';
import { parseApiError } from '../../core/utils/api-error.util';

interface RetentionRecord {
  courseId: string;
  archivedAt: string;
  expiresAt: string;
  status: string;
}

interface DriftCheck {
  id: string;
  triggerReason: string;
  modelId: string;
  modelVersion: string;
  avgDeviation: number;
  maxDimDeviation: number;
  driftDetected: boolean;
  checkedAt: string;
}

@Component({
  selector: 'app-admin-retention-and-drift',
  standalone: true,
  imports: [TranslatePipe, LucideAngularModule],
  templateUrl: './admin-retention-and-drift.component.html'
})
export class AdminRetentionAndDriftComponent implements OnInit {
  private readonly http = inject(HttpClient);

  readonly ShieldCheckIcon = ShieldCheck;
  readonly ShieldAlertIcon = ShieldAlert;

  readonly records = signal<RetentionRecord[]>([]);
  readonly driftChecks = signal<DriftCheck[]>([]);
  readonly messageKey = signal<string | null>(null);
  readonly errorKey = signal<string | null>(null);

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.http.get<{ items: RetentionRecord[] }>('/api/v1/iam/admin/retention').subscribe({
      next: (r) => this.records.set(r.items ?? []),
      error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
    });
    this.http.get<{ items: DriftCheck[] }>('/api/v1/ai/admin/drift/checks').subscribe({
      next: (r) => this.driftChecks.set(r.items ?? []),
      error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
    });
  }

  evaluateWarnings(): void {
    this.http.post('/api/v1/iam/admin/retention/evaluate', {}).subscribe({
      next: () => {
        this.messageKey.set('retention.messages.evaluated');
        this.reload();
      },
      error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
    });
  }

  decide(courseId: string, decision: 'EXTEND' | 'ANONYMIZE'): void {
    this.http
      .post(`/api/v1/iam/admin/retention/${courseId}/decide`, {
        decision,
        extendYears: decision === 'EXTEND' ? 1 : undefined,
        note: `ADMIN decision: ${decision}`
      })
      .subscribe({
        next: () => {
          this.messageKey.set(
            decision === 'EXTEND' ? 'retention.messages.extended' : 'retention.messages.anonymized'
          );
          this.reload();
        },
        error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
      });
  }

  runDriftCheck(): void {
    this.http
      .post('/api/v1/ai/admin/drift/check', {
        triggerReason: 'MANUAL_ADMIN',
        observedAvgDeviation: 0,
        observedMaxDimDeviation: 0
      })
      .subscribe({
        next: () => {
          this.messageKey.set('drift.messages.checked');
          this.reload();
        },
        error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
      });
  }
}
