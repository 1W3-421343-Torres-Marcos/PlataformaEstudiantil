import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { ArrowLeft, LucideAngularModule, Play, Sparkles } from 'lucide-angular';
import {
  ChallengeDifficulty,
  LlmChallengeView,
  SubmissionView
} from '../../core/models/academic.models';
import { AcademicService } from '../../core/services/academic.service';
import { parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-llm-practice',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './llm-practice.component.html'
})
export class LlmPracticeComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly academicService = inject(AcademicService);

  readonly SparklesIcon = Sparkles;
  readonly PlayIcon = Play;
  readonly BackIcon = ArrowLeft;

  readonly courseId = signal('');
  readonly topic = signal('');
  readonly difficulty = signal<ChallengeDifficulty>('BASICO');
  readonly language = signal('python');
  readonly items = signal<LlmChallengeView[]>([]);
  readonly selected = signal<LlmChallengeView | null>(null);
  readonly code = signal('');
  readonly lastSubmission = signal<SubmissionView | null>(null);
  readonly busy = signal(false);
  readonly errorKey = signal<string | null>(null);

  ngOnInit(): void {
    const cid = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(cid);
    if (cid) {
      this.reload();
    }
  }

  reload(): void {
    this.academicService.listMyLlmChallenges(this.courseId()).subscribe({
      next: (res) => {
        this.items.set(res.items ?? []);
        if (!this.selected() && res.items.length > 0) {
          this.selectChallenge(res.items[0]);
        }
      },
      error: (err) => this.errorKey.set(parseApiError(err).i18nKey)
    });
  }

  generate(): void {
    const t = this.topic().trim();
    if (t.length < 2 || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.errorKey.set(null);
    this.academicService
      .generateLlmChallenge(this.courseId(), {
        topic: t,
        difficulty: this.difficulty(),
        language: this.language()
      })
      .subscribe({
        next: (created) => {
          this.busy.set(false);
          this.topic.set('');
          this.items.update((curr) => [created, ...curr]);
          this.selectChallenge(created);
        },
        error: (err) => {
          this.busy.set(false);
          this.errorKey.set(parseApiError(err).i18nKey);
        }
      });
  }

  selectChallenge(item: LlmChallengeView): void {
    this.selected.set(item);
    this.code.set(item.starterCode ?? '');
    this.lastSubmission.set(null);
  }

  submit(): void {
    const current = this.selected();
    if (!current || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.errorKey.set(null);
    this.academicService
      .submitChallenge(this.courseId(), current.id, {
        sourceCode: this.code(),
        languageId: current.languageId,
        theoreticalAnswer: null
      })
      .subscribe({
        next: (res) => {
          this.busy.set(false);
          this.lastSubmission.set(res);
        },
        error: (err) => {
          this.busy.set(false);
          this.errorKey.set(parseApiError(err).i18nKey);
        }
      });
  }
}
