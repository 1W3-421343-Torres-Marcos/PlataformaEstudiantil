import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { CheckCircle2, LucideAngularModule } from 'lucide-angular';
import { CourseSurveyStatusView, PendingSurveyView } from '../../core/models/engagement.models';
import { EngagementService } from '../../core/services/engagement.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';
import { CsatSurveyModalComponent } from '../../shared/components/csat-survey-modal/csat-survey-modal.component';

@Component({
  selector: 'app-course-survey-gate',
  standalone: true,
  imports: [RouterLink, TranslatePipe, LucideAngularModule, CsatSurveyModalComponent],
  templateUrl: './course-survey-gate.component.html'
})
export class CourseSurveyGateComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly engagementService = inject(EngagementService);

  readonly CheckIcon = CheckCircle2;

  readonly courseId = signal('');
  readonly loading = signal(true);
  readonly status = signal<CourseSurveyStatusView | null>(null);
  readonly activeSurvey = signal<PendingSurveyView | null>(null);
  readonly apiError = signal<ParsedApiError | null>(null);

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(id);
    if (id) {
      this.loadGate(id);
    }
  }

  loadGate(courseId: string): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.engagementService.getCourseSurveyStatus(courseId).subscribe({
      next: (st) => {
        this.status.set(st);
        if (st.surveyRequired && !st.gateSatisfied && st.surveyPeriodId) {
          this.engagementService.listPendingSurveys().subscribe({
            next: (pending) => {
              const found = pending.find((p) => p.surveyPeriodId === st.surveyPeriodId);
              this.activeSurvey.set(
                found ?? {
                  surveyPeriodId: st.surveyPeriodId!,
                  surveyKind: 'COURSE_CLOSING',
                  targetScopeId: courseId,
                  title: '',
                  opensAt: new Date().toISOString(),
                  closesAt: null
                }
              );
              this.loading.set(false);
            },
            error: () => {
              this.activeSurvey.set({
                surveyPeriodId: st.surveyPeriodId!,
                surveyKind: 'COURSE_CLOSING',
                targetScopeId: courseId,
                title: '',
                opensAt: new Date().toISOString(),
                closesAt: null
              });
              this.loading.set(false);
            }
          });
        } else {
          this.loading.set(false);
        }
      },
      error: (err: unknown) => {
        this.loading.set(false);
        this.apiError.set(parseApiError(err, 'surveys.errors.loadFailed'));
      }
    });
  }

  onSurveyCompleted(): void {
    void this.router.navigate(['/courses', this.courseId(), 'my-result']);
  }
}
