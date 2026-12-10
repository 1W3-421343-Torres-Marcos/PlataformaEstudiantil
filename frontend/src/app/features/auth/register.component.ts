import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { CheckCircle2, LucideAngularModule, UserPlus } from 'lucide-angular';
import { ActivationResult, RegistrationResult } from '../../core/models/iam.models';
import { AuthService } from '../../core/services/auth.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './register.component.html'
})
export class RegisterComponent implements OnInit {
  private readonly authService = inject(AuthService);
  private readonly route = inject(ActivatedRoute);

  readonly RegisterIcon = UserPlus;
  readonly CheckIcon = CheckCircle2;

  readonly mode = signal<'register' | 'activate'>('register');
  readonly loading = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);

  readonly firstName = signal('');
  readonly lastName = signal('');
  readonly legajo = signal('');
  readonly email = signal('');
  readonly username = signal('');
  readonly password = signal('');
  readonly role = signal<'ALUMNO' | 'PROFESOR'>('ALUMNO');
  readonly registrationResult = signal<RegistrationResult | null>(null);

  readonly activationToken = signal('');
  readonly activationResult = signal<ActivationResult | null>(null);

  ngOnInit(): void {
    const routeMode = this.route.snapshot.data['mode'];
    const tokenParam = this.route.snapshot.queryParamMap.get('token');
    if (routeMode === 'activate' || tokenParam) {
      this.mode.set('activate');
      if (tokenParam) {
        this.activationToken.set(tokenParam);
      }
    }
  }

  submitRegister(): void {
    this.loading.set(true);
    this.apiError.set(null);
    this.registrationResult.set(null);

    this.authService
      .register({
        firstName: this.firstName().trim(),
        lastName: this.lastName().trim(),
        legajo: this.legajo().trim(),
        email: this.email().trim(),
        username: this.username().trim(),
        password: this.password(),
        role: this.role()
      })
      .subscribe({
        next: (result) => {
          this.registrationResult.set(result);
          this.loading.set(false);
        },
        error: (err: unknown) => {
          this.apiError.set(parseApiError(err, 'auth.errors.registerFailed'));
          this.loading.set(false);
        }
      });
  }

  submitActivate(): void {
    this.loading.set(true);
    this.apiError.set(null);
    this.activationResult.set(null);

    this.authService.activate({ token: this.activationToken().trim() }).subscribe({
      next: (result) => {
        this.activationResult.set(result);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.apiError.set(parseApiError(err, 'auth.errors.activationFailed'));
        this.loading.set(false);
      }
    });
  }
}
