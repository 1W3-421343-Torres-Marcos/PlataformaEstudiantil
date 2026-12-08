import { HttpClient } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { TranslatePipe } from '@ngx-translate/core';
import { Activity, LucideAngularModule, RefreshCw } from 'lucide-angular';
import { CORRELATION_ID_HEADER } from '../../core/interceptors/correlation-id.interceptor';
import { ViewportService } from '../../core/services/viewport.service';

interface ActuatorHealthResponse {
  status: string;
  components?: {
    redis?: {
      status?: string;
    };
  };
}

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [TranslatePipe, LucideAngularModule],
  templateUrl: './dashboard.component.html'
})
export class DashboardComponent implements OnInit {
  private readonly http = inject(HttpClient);
  readonly viewport = inject(ViewportService);

  readonly loading = signal(false);
  readonly gatewayStatus = signal<string | null>(null);
  readonly redisStatus = signal<string | null>(null);
  readonly correlationId = signal<string | null>(null);
  readonly hasError = signal(false);

  readonly ActivityIcon = Activity;
  readonly RefreshIcon = RefreshCw;

  ngOnInit(): void {
    this.checkHealth();
  }

  checkHealth(): void {
    this.loading.set(true);
    this.hasError.set(false);

    this.http.get<ActuatorHealthResponse>('/actuator/health', { observe: 'response' }).subscribe({
      next: (resp) => {
        this.gatewayStatus.set(resp.body?.status ?? null);
        this.redisStatus.set(resp.body?.components?.redis?.status ?? null);
        this.correlationId.set(resp.headers.get(CORRELATION_ID_HEADER));
        this.loading.set(false);
      },
      error: () => {
        this.hasError.set(true);
        this.gatewayStatus.set(null);
        this.redisStatus.set(null);
        this.loading.set(false);
      }
    });
  }
}
