import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { AuthService } from '../../core/services/auth.service';
import { LoginComponent } from './login.component';

describe('LoginComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;
  let router: Router;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTranslateService({ defaultLanguage: 'es' })
      ]
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.verify();
    authService.logout();
  });

  it('ejecuta flujo login -> TOTP -> T&C 4 puntos -> almacena JWT RS256', () => {
    const navigateSpy = spyOn(router, 'navigateByUrl').and.resolveTo(true);
    const fixture = TestBed.createComponent(LoginComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    component.identifier.set('admin');
    component.password.set('AdminPass123!');
    component.submitCredentials();

    const loginReq = httpMock.expectOne('/api/v1/iam/auth/login');
    expect(loginReq.request.method).toBe('POST');
    loginReq.flush({
      nextStep: 'TOTP_SETUP_REQUIRED',
      challengeToken: 'chg-1',
      otpauthUri: 'otpauth://totp/CodePath:admin?secret=ABC',
      manualSecret: 'ABC'
    });

    expect(component.stage()).toBe('TOTP');
    expect(component.manualSecret()).toBe('ABC');

    component.totpCode.set('123456');
    component.submitTotp();

    const totpReq = httpMock.expectOne('/api/v1/iam/auth/totp/verify');
    totpReq.flush({
      status: 'TERMS_ACCEPTANCE_REQUIRED',
      onboardingToken: 'onb-1',
      termsVersion: 'v1.0',
      termsPoints: ['P1', 'P2', 'P3', 'P4'],
      accessToken: null,
      expiresInSeconds: 0,
      role: 'ADMIN',
      firstLoginCompleted: false
    });

    expect(component.stage()).toBe('TERMS');

    component.acceptAcademicRetention.set(true);
    component.acceptSocialChatPurge.set(true);
    component.acceptAnonymousSurveys.set(true);
    component.acceptLlmProviders.set(true);
    component.submitAcceptTerms();

    const termsReq = httpMock.expectOne('/api/v1/iam/auth/terms/accept');
    termsReq.flush({
      status: 'AUTHENTICATED',
      onboardingToken: null,
      termsVersion: 'v1.0',
      termsPoints: [],
      accessToken: 'jwt.admin.token',
      expiresInSeconds: 3600,
      role: 'ADMIN',
      firstLoginCompleted: true
    });

    const meReq = httpMock.expectOne('/api/v1/iam/me');
    meReq.flush({
      id: 'u-1',
      username: 'admin',
      email: 'admin@codepath.local',
      firstName: 'Admin',
      lastName: 'Root',
      legajo: 'ADM-001',
      role: 'ADMIN',
      githubUsername: null,
      avatarId: null,
      firstLoginCompleted: true,
      totpEnabled: true
    });

    expect(authService.accessToken()).toBe('jwt.admin.token');
    expect(navigateSpy).toHaveBeenCalledWith('/dashboard');
  });
});
