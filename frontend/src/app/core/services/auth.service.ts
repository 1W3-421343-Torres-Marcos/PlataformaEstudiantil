import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { CourseStatus } from '../models/academic.models';
import {
  AcceptTermsRequest,
  ActivateRequest,
  ActivationResult,
  AuthStepResponse,
  ChangeRequiredPasswordRequest,
  LoginChallengeResponse,
  LoginRequest,
  OnboardingRequest,
  RegisterRequest,
  RegistrationResult,
  TotpVerifyRequest,
  UserProfileView,
  UserRole
} from '../models/iam.models';

export interface ActiveCourseContext {
  id: string;
  title: string;
  status: CourseStatus;
}

const TOKEN_STORAGE_KEY = 'codepath_access_token';
const ACTIVE_COURSE_STORAGE_KEY = 'codepath_active_course';

function readSessionValue(key: string): string | null {
  try {
    return typeof sessionStorage !== 'undefined' ? sessionStorage.getItem(key) : null;
  } catch {
    return null;
  }
}

function writeSessionValue(key: string, value: string | null): void {
  try {
    if (typeof sessionStorage === 'undefined') {
      return;
    }
    if (value === null) {
      sessionStorage.removeItem(key);
    } else {
      sessionStorage.setItem(key, value);
    }
  } catch {
    // Ignorar errores de almacenamiento restringido en sandbox/tests
  }
}

function readStoredCourse(): ActiveCourseContext | null {
  const raw = readSessionValue(ACTIVE_COURSE_STORAGE_KEY);
  if (!raw) {
    return null;
  }
  try {
    return JSON.parse(raw) as ActiveCourseContext;
  } catch {
    return null;
  }
}

function extractJwtRole(token: string | null): UserRole | null {
  if (!token) {
    return null;
  }
  const parts = token.split('.');
  if (parts.length !== 3) {
    return null;
  }
  try {
    const normalized = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const json = atob(normalized);
    const payload = JSON.parse(json) as { role?: string };
    if (payload.role === 'ADMIN' || payload.role === 'PROFESOR' || payload.role === 'ALUMNO') {
      return payload.role;
    }
    return null;
  } catch {
    return null;
  }
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/iam';

  readonly accessToken = signal<string | null>(readSessionValue(TOKEN_STORAGE_KEY));
  readonly profile = signal<UserProfileView | null>(null);
  readonly activeCourse = signal<ActiveCourseContext | null>(readStoredCourse());

  readonly isAuthenticated = computed(() => Boolean(this.accessToken()));
  readonly userRole = computed<UserRole | null>(
    () => this.profile()?.role ?? extractJwtRole(this.accessToken())
  );

  register(payload: RegisterRequest): Observable<RegistrationResult> {
    return this.http.post<RegistrationResult>(`${this.baseUrl}/register`, payload);
  }

  activate(payload: ActivateRequest): Observable<ActivationResult> {
    return this.http.post<ActivationResult>(`${this.baseUrl}/register/activate`, payload);
  }

  login(payload: LoginRequest): Observable<LoginChallengeResponse> {
    return this.http.post<LoginChallengeResponse>(`${this.baseUrl}/auth/login`, payload);
  }

  verifyTotp(payload: TotpVerifyRequest): Observable<AuthStepResponse> {
    return this.http.post<AuthStepResponse>(`${this.baseUrl}/auth/totp/verify`, payload);
  }

  changeRequiredPassword(payload: ChangeRequiredPasswordRequest): Observable<AuthStepResponse> {
    return this.http.post<AuthStepResponse>(`${this.baseUrl}/auth/password/change-required`, payload);
  }

  acceptTerms(payload: AcceptTermsRequest): Observable<AuthStepResponse> {
    return this.http.post<AuthStepResponse>(`${this.baseUrl}/auth/terms/accept`, payload);
  }

  loadProfile(): Observable<UserProfileView> {
    return this.http.get<UserProfileView>(`${this.baseUrl}/me`).pipe(
      tap((user) => this.profile.set(user))
    );
  }

  completeOnboarding(payload: OnboardingRequest): Observable<UserProfileView> {
    return this.http.patch<UserProfileView>(`${this.baseUrl}/me/onboarding`, payload).pipe(
      tap((user) => this.profile.set(user))
    );
  }

  setSession(token: string, profile: UserProfileView | null = null): void {
    this.accessToken.set(token);
    writeSessionValue(TOKEN_STORAGE_KEY, token);
    if (profile) {
      this.profile.set(profile);
    }
  }

  setActiveCourse(course: ActiveCourseContext | null): void {
    this.activeCourse.set(course);
    writeSessionValue(ACTIVE_COURSE_STORAGE_KEY, course ? JSON.stringify(course) : null);
  }

  logout(): void {
    this.accessToken.set(null);
    this.profile.set(null);
    this.activeCourse.set(null);
    writeSessionValue(TOKEN_STORAGE_KEY, null);
    writeSessionValue(ACTIVE_COURSE_STORAGE_KEY, null);
  }
}
