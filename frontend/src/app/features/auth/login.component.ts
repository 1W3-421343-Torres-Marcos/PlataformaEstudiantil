import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { KeyRound, Lock, LucideAngularModule, ShieldCheck } from 'lucide-angular';
import { AuthStepResponse, LoginChallengeNextStep } from '../../core/models/iam.models';
import { AuthService } from '../../core/services/auth.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

type LoginFlowStage = 'CREDENTIALS' | 'TOTP' | 'PASSWORD_CHANGE' | 'TERMS';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './login.component.html'
})
export class LoginComponent {
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly LockIcon = Lock;
  readonly ShieldIcon = ShieldCheck;
  readonly KeyIcon = KeyRound;

  readonly stage = signal<LoginFlowStage>('CREDENTIALS');
  readonly loading = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);

  readonly identifier = signal('');
  readonly password = signal('');

  readonly challengeToken = signal('');
  readonly totpNextStep = signal<LoginChallengeNextStep>('TOTP_REQUIRED');
  readonly manualSecret = signal<string | null>(null);
  readonly otpauthUri = signal<string | null>(null);
  readonly totpCode = signal('');

  readonly onboardingToken = signal('');
  readonly newPassword = signal('');

  readonly termsVersion = signal<string | null>(null);
  readonly termsPoints = signal<string[]>([]);
  readonly acceptAcademicRetention = signal(false);
  readonly acceptSocialChatPurge = signal(false);
  readonly acceptAnonymousSurveys = signal(false);
  readonly acceptLlmProviders = signal(false);

  submitCredentials(): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.authService
      .login({ identifier: this.identifier().trim(), password: this.password() })
      .subscribe({
        next: (res) => {
          this.challengeToken.set(res.challengeToken);
          this.totpNextStep.set(res.nextStep);
          this.manualSecret.set(res.manualSecret);
          this.otpauthUri.set(res.otpauthUri);
          this.stage.set('TOTP');
          this.loading.set(false);
        },
        error: (err: unknown) => {
          this.apiError.set(parseApiError(err, 'auth.errors.invalidCredentials'));
          this.loading.set(false);
        }
      });
  }

  submitTotp(): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.authService
      .verifyTotp({ challengeToken: this.challengeToken(), code: this.totpCode().trim() })
      .subscribe({
        next: (res) => this.handleAuthStepResponse(res),
        error: (err: unknown) => {
          this.apiError.set(parseApiError(err, 'auth.errors.invalidTotp'));
          this.loading.set(false);
        }
      });
  }

  submitRequiredPasswordChange(): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.authService
      .changeRequiredPassword({
        onboardingToken: this.onboardingToken(),
        newPassword: this.newPassword()
      })
      .subscribe({
        next: (res) => this.handleAuthStepResponse(res),
        error: (err: unknown) => {
          this.apiError.set(parseApiError(err, 'auth.errors.passwordChangeFailed'));
          this.loading.set(false);
        }
      });
  }

  submitAcceptTerms(): void {
    this.loading.set(true);
    this.apiError.set(null);

    this.authService
      .acceptTerms({
        onboardingToken: this.onboardingToken(),
        acceptAcademicRetention: this.acceptAcademicRetention(),
        acceptSocialChatPurge: this.acceptSocialChatPurge(),
        acceptAnonymousSurveys: this.acceptAnonymousSurveys(),
        acceptLlmProviders: this.acceptLlmProviders()
      })
      .subscribe({
        next: (res) => this.handleAuthStepResponse(res),
        error: (err: unknown) => {
          this.apiError.set(parseApiError(err, 'auth.errors.termsRequired'));
          this.loading.set(false);
        }
      });
  }

  allTermsAccepted(): boolean {
    return (
      this.acceptAcademicRetention() &&
      this.acceptSocialChatPurge() &&
      this.acceptAnonymousSurveys() &&
      this.acceptLlmProviders()
    );
  }

  private handleAuthStepResponse(res: AuthStepResponse): void {
    this.loading.set(false);
    if (res.status === 'PASSWORD_CHANGE_REQUIRED') {
      this.onboardingToken.set(res.onboardingToken ?? '');
      this.stage.set('PASSWORD_CHANGE');
      return;
    }
    if (res.status === 'TERMS_ACCEPTANCE_REQUIRED') {
      this.onboardingToken.set(res.onboardingToken ?? '');
      this.termsVersion.set(res.termsVersion);
      this.termsPoints.set(res.termsPoints ?? []);
      this.stage.set('TERMS');
      return;
    }
    if (res.status === 'AUTHENTICATED' && res.accessToken) {
      this.authService.setSession(res.accessToken);
      this.authService.loadProfile().subscribe({
        next: () => this.navigateAfterLogin(),
        error: () => this.navigateAfterLogin()
      });
    }
  }

  private navigateAfterLogin(): void {
    const returnUrl = this.route.snapshot.queryParamMap.get('returnUrl');
    const target = returnUrl && returnUrl.startsWith('/') ? returnUrl : '/dashboard';
    void this.router.navigateByUrl(target);
  }
}
