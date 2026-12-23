import { Component, ElementRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TranslatePipe } from '@ngx-translate/core';
import { AlertTriangle, Lock, LucideAngularModule, Star } from 'lucide-angular';
import { PendingSurveyView, SurveyCompletionView } from '../../../core/models/engagement.models';
import { EngagementService } from '../../../core/services/engagement.service';
import { ParsedApiError, parseApiError } from '../../../core/utils/api-error.util';

@Component({
  selector: 'app-csat-survey-modal',
  standalone: true,
  imports: [FormsModule, TranslatePipe, LucideAngularModule],
  templateUrl: './csat-survey-modal.component.html'
})
export class CsatSurveyModalComponent {
  private readonly engagementService = inject(EngagementService);

  readonly survey = input.required<PendingSurveyView>();
  readonly allowClose = input(false);

  readonly completed = output<SurveyCompletionView>();
  readonly closed = output<void>();

  readonly StarIcon = Star;
  readonly LockIcon = Lock;
  readonly AlertTriangleIcon = AlertTriangle;
  readonly stars = [1, 2, 3, 4, 5];

  readonly commentInput = viewChild<ElementRef<HTMLTextAreaElement>>('commentInput');

  readonly dim1Score = signal<number | null>(null);
  readonly dim2Score = signal<number | null>(null);
  readonly dim3Score = signal<number | null>(null);
  readonly commentText = signal('');
  readonly submitting = signal(false);
  readonly validationErrorKey = signal<string | null>(null);
  readonly apiError = signal<ParsedApiError | null>(null);
  readonly moderationBlocked = signal(false);

  readonly requiresComment = computed(() => {
    const scores = [this.dim1Score(), this.dim2Score(), this.dim3Score()];
    return scores.some((s) => s === 1 || s === 5);
  });

  readonly canSubmit = computed(() => {
    return (
      this.dim1Score() !== null &&
      this.dim2Score() !== null &&
      this.dim3Score() !== null &&
      !this.submitting()
    );
  });

  setScore(dimension: 1 | 2 | 3, value: number): void {
    if (dimension === 1) {
      this.dim1Score.set(value);
    } else if (dimension === 2) {
      this.dim2Score.set(value);
    } else {
      this.dim3Score.set(value);
    }
    this.validationErrorKey.set(null);
    this.apiError.set(null);
  }

  submit(): void {
    const d1 = this.dim1Score();
    const d2 = this.dim2Score();
    const d3 = this.dim3Score();
    if (d1 === null || d2 === null || d3 === null) {
      this.validationErrorKey.set('surveys.validation.scoresRequired');
      return;
    }
    const comment = this.commentText().trim();
    if (this.requiresComment() && comment.length === 0) {
      this.validationErrorKey.set('surveys.validation.extremeCommentRequired');
      return;
    }

    this.submitting.set(true);
    this.validationErrorKey.set(null);
    this.apiError.set(null);
    this.moderationBlocked.set(false);

    this.engagementService
      .submitSurvey(this.survey().surveyPeriodId, {
        dim1Score: d1,
        dim2Score: d2,
        dim3Score: d3,
        commentText: comment || null
      })
      .subscribe({
        next: (result) => {
          this.submitting.set(false);
          this.completed.emit(result);
        },
        error: (err: unknown) => {
          this.submitting.set(false);
          const parsed = parseApiError(err, 'surveys.errors.submitFailed');
          this.apiError.set(parsed);
          if (parsed.code === 'SURVEY_COMMENT_MODERATION_BLOCKED') {
            this.moderationBlocked.set(true);
            queueMicrotask(() => this.commentInput()?.nativeElement.focus());
          }
        }
      });
  }

  decline(): void {
    if (this.submitting()) {
      return;
    }
    this.submitting.set(true);
    this.validationErrorKey.set(null);
    this.apiError.set(null);

    this.engagementService.declineSurvey(this.survey().surveyPeriodId).subscribe({
      next: (result) => {
        this.submitting.set(false);
        this.completed.emit(result);
      },
      error: (err: unknown) => {
        this.submitting.set(false);
        this.apiError.set(parseApiError(err, 'surveys.errors.declineFailed'));
      }
    });
  }
}
