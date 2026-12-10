import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TranslatePipe } from '@ngx-translate/core';
import { History, LucideAngularModule, Save, SlidersHorizontal } from 'lucide-angular';
import { ParameterHistoryView, ParameterView } from '../../core/models/iam.models';
import { ParametersService } from '../../core/services/parameters.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-parameters-admin',
  standalone: true,
  imports: [FormsModule, TranslatePipe, LucideAngularModule],
  templateUrl: './parameters-admin.component.html'
})
export class ParametersAdminComponent implements OnInit {
  private readonly parametersService = inject(ParametersService);

  readonly SlidersIcon = SlidersHorizontal;
  readonly SaveIcon = Save;
  readonly HistoryIcon = History;

  readonly parameters = signal<ParameterView[]>([]);
  readonly draftValues = signal<Record<string, string>>({});
  readonly selectedHistoryCode = signal<string | null>(null);
  readonly historyEntries = signal<ParameterHistoryView[]>([]);
  readonly loadingHistory = signal(false);
  readonly loading = signal(false);
  readonly savingCode = signal<string | null>(null);
  readonly savedCode = signal<string | null>(null);
  readonly apiError = signal<ParsedApiError | null>(null);

  ngOnInit(): void {
    this.loadParameters();
  }

  loadParameters(): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.parametersService.listParameters().subscribe({
      next: (list) => {
        this.parameters.set(list);
        const drafts: Record<string, string> = {};
        for (const item of list) {
          drafts[item.code] = this.formatValue(item.value);
        }
        this.draftValues.set(drafts);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'parameters.errors.loadFailed'));
        this.loading.set(false);
      }
    });
  }

  updateDraft(code: string, value: string): void {
    this.draftValues.update((current) => ({ ...current, [code]: value }));
  }

  saveParameter(param: ParameterView): void {
    this.savingCode.set(param.code);
    this.savedCode.set(null);
    this.apiError.set(null);

    const raw = this.draftValues()[param.code] ?? '';
    const parsedValue = this.parseValue(raw, param.valueType);

    this.parametersService.updateParameter(param.code, parsedValue).subscribe({
      next: (updated) => {
        this.parameters.update((items) =>
          items.map((p) => (p.code === updated.code ? updated : p))
        );
        this.draftValues.update((d) => ({
          ...d,
          [updated.code]: this.formatValue(updated.value)
        }));
        this.savingCode.set(null);
        this.savedCode.set(updated.code);
        if (this.selectedHistoryCode() === updated.code) {
          this.loadHistory(updated.code);
        }
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'parameters.errors.saveFailed'));
        this.savingCode.set(null);
      }
    });
  }

  loadHistory(code: string): void {
    this.selectedHistoryCode.set(code);
    this.historyEntries.set([]);
    this.loadingHistory.set(true);
    this.apiError.set(null);

    this.parametersService.getHistory(code).subscribe({
      next: (entries) => {
        this.historyEntries.set(entries);
        this.loadingHistory.set(false);
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'parameters.errors.historyFailed'));
        this.loadingHistory.set(false);
      }
    });
  }

  formatValue(value: unknown): string {
    if (value === null || value === undefined) {
      return '';
    }
    if (typeof value === 'object') {
      return JSON.stringify(value);
    }
    return String(value);
  }

  private parseValue(raw: string, valueType: string): unknown {
    const trimmed = raw.trim();
    const normalizedType = valueType.toUpperCase();
    if (normalizedType === 'BOOLEAN') {
      return trimmed.toLowerCase() === 'true';
    }
    if (
      normalizedType === 'INTEGER' ||
      normalizedType === 'INT' ||
      normalizedType === 'PERCENT' ||
      normalizedType === 'DECIMAL' ||
      normalizedType === 'NUMBER'
    ) {
      const num = Number(trimmed);
      return Number.isNaN(num) ? trimmed : num;
    }
    if (
      normalizedType === 'JSON' ||
      normalizedType === 'JSON_OBJECT' ||
      normalizedType === 'JSON_ARRAY'
    ) {
      try {
        return JSON.parse(trimmed);
      } catch {
        return trimmed;
      }
    }
    return trimmed;
  }
}
