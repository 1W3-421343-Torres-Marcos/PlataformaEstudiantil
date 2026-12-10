import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { authInterceptor } from './auth.interceptor';

describe('authInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let authService: AuthService;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting()
      ]
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
  });

  afterEach(() => {
    httpMock.verify();
    authService.logout();
  });

  it('adjunta Authorization Bearer en endpoints protegidos /api/v1/academic', () => {
    authService.setSession('jwt-token-test');

    http.get('/api/v1/academic/courses/mine').subscribe();
    const req = httpMock.expectOne('/api/v1/academic/courses/mine');
    expect(req.request.headers.get('Authorization')).toBe('Bearer jwt-token-test');
    req.flush([]);
  });

  it('no adjunta Bearer en rutas públicas /api/v1/iam/auth/login', () => {
    authService.setSession('jwt-token-test');

    http.post('/api/v1/iam/auth/login', { identifier: 'u', password: 'p' }).subscribe();
    const req = httpMock.expectOne('/api/v1/iam/auth/login');
    expect(req.request.headers.has('Authorization')).toBeFalse();
    req.flush({});
  });
});
