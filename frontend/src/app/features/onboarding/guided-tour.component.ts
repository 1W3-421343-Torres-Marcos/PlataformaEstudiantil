import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { CheckCircle2, Coins, GitBranch, LucideAngularModule, ShieldCheck, Sparkles } from 'lucide-angular';
import { GuidedTourStatusView } from '../../core/models/academic.models';
import { AuthService } from '../../core/services/auth.service';
import { GamificationService } from '../../core/services/gamification.service';
import { GuidedTourService } from '../../core/services/guided-tour.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-guided-tour',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './guided-tour.component.html'
})
export class GuidedTourComponent implements OnInit {
  private readonly tourService = inject(GuidedTourService);
  private readonly authService = inject(AuthService);
  private readonly gamificationService = inject(GamificationService);
  private readonly router = inject(Router);

  readonly CheckIcon = CheckCircle2;
  readonly GitIcon = GitBranch;
  readonly CoinsIcon = Coins;
  readonly ShieldIcon = ShieldCheck;
  readonly SparklesIcon = Sparkles;

  readonly loading = signal(true);
  readonly submitting = signal(false);
  readonly status = signal<GuidedTourStatusView | null>(null);
  readonly error = signal<ParsedApiError | null>(null);
  readonly feedbackKey = signal<string | null>(null);

  readonly gitCommand = signal('');
  readonly activeGitStepIndex = signal(0);
  readonly gitSteps = ['GIT_STATUS', 'GIT_BRANCH', 'GIT_COMMIT', 'GIT_PUSH'] as const;

  readonly draftTitle = signal('');
  readonly draftDifficulty = signal<'BASICO' | 'MEDIO' | 'AVANZADO'>('BASICO');
  readonly draftMandatory = signal(true);
  readonly draftMaxRetries = signal(2);
  readonly adminAck = signal(false);

  readonly userRole = this.authService.userRole;
  readonly activeWallet = this.gamificationService.activeWallet;

  readonly currentGitStep = computed(() => {
    const s = this.status();
    if (!s) {
      return this.gitSteps[0];
    }
    const pending = this.gitSteps.find((step) => !s.completedSteps.includes(step));
    return pending ?? this.gitSteps[this.gitSteps.length - 1];
  });

  readonly allRoleStepsDone = computed(() => {
    const s = this.status();
    if (!s) {
      return false;
    }
    return s.requiredSteps.every((step) => s.completedSteps.includes(step));
  });

  ngOnInit(): void {
    this.loadStatus();
  }

  loadStatus(): void {
    this.loading.set(true);
    this.tourService.getMandatoryStatus(true).subscribe({
      next: (res) => {
        this.status.set(res);
        this.loading.set(false);
        if (res.rewardCourseId) {
          this.gamificationService.refreshActiveWallet(res.rewardCourseId);
        }
      },
      error: (err) => {
        this.loading.set(false);
        this.error.set(parseApiError(err));
      }
    });
  }

  completeGeneral(): void {
    this.submitting.set(true);
    this.error.set(null);
    this.tourService.completeGeneral().subscribe({
      next: (res) => {
        this.status.set(res);
        this.submitting.set(false);
      },
      error: (err) => {
        this.submitting.set(false);
        this.error.set(parseApiError(err));
      }
    });
  }

  submitGitStep(): void {
    const cmd = this.gitCommand().trim();
    if (!cmd) {
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    this.feedbackKey.set(null);
    this.tourService.validateRoleStep(this.currentGitStep(), { command: cmd }).subscribe({
      next: (res) => {
        this.status.set(res.progress);
        this.submitting.set(false);
        if (res.valid) {
          this.gitCommand.set('');
          this.feedbackKey.set('tour.feedback.stepValidated');
        } else {
          this.feedbackKey.set(`tour.feedback.${res.feedbackCode}`);
        }
      },
      error: (err) => {
        this.submitting.set(false);
        this.error.set(parseApiError(err));
      }
    });
  }

  submitProfessorDraft(): void {
    this.submitting.set(true);
    this.error.set(null);
    this.feedbackKey.set(null);
    this.tourService
      .validateRoleStep('CHALLENGE_DRAFT', {
        title: this.draftTitle(),
        difficulty: this.draftDifficulty(),
        mandatory: this.draftMandatory(),
        maxRetries: this.draftMaxRetries()
      })
      .subscribe({
        next: (res) => {
          this.status.set(res.progress);
          this.submitting.set(false);
          this.feedbackKey.set(
            res.valid ? 'tour.feedback.stepValidated' : `tour.feedback.${res.feedbackCode}`
          );
        },
        error: (err) => {
          this.submitting.set(false);
          this.error.set(parseApiError(err));
        }
      });
  }

  submitAdminAck(): void {
    this.submitting.set(true);
    this.error.set(null);
    this.tourService
      .validateRoleStep('ADMIN_GOVERNANCE_ACK', { acknowledged: this.adminAck() })
      .subscribe({
        next: (res) => {
          this.status.set(res.progress);
          this.submitting.set(false);
          this.feedbackKey.set(
            res.valid ? 'tour.feedback.stepValidated' : `tour.feedback.${res.feedbackCode}`
          );
        },
        error: (err) => {
          this.submitting.set(false);
          this.error.set(parseApiError(err));
        }
      });
  }

  completeRole(): void {
    this.submitting.set(true);
    this.error.set(null);
    this.tourService.completeRole().subscribe({
      next: (res) => {
        this.status.set(res);
        this.submitting.set(false);
        if (res.rewardCourseId) {
          this.gamificationService.refreshActiveWallet(res.rewardCourseId);
        }
      },
      error: (err) => {
        this.submitting.set(false);
        this.error.set(parseApiError(err));
      }
    });
  }

  completeRedemption(): void {
    this.submitting.set(true);
    this.error.set(null);
    this.tourService.completeRedemption().subscribe({
      next: (res) => {
        this.status.set(res);
        this.submitting.set(false);
        void this.router.navigate(['/dashboard']);
      },
      error: (err) => {
        this.submitting.set(false);
        this.error.set(parseApiError(err));
      }
    });
  }
}
