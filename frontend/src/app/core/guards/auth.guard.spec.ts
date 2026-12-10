import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { authGuard } from './auth.guard';
import { roleGuard } from './role.guard';

describe('authGuard y roleGuard', () => {
  let authService: AuthService;
  const dummyRoute = {} as ActivatedRouteSnapshot;
  const dummyState = { url: '/admin/parameters' } as RouterStateSnapshot;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()]
    });
    authService = TestBed.inject(AuthService);
  });

  afterEach(() => {
    authService.logout();
  });

  it('authGuard redirige a /auth/login sin sesión activa', () => {
    const result = TestBed.runInInjectionContext(() => authGuard(dummyRoute, dummyState));

    expect(result instanceof UrlTree).toBeTrue();
    expect((result as UrlTree).toString()).toBe('/auth/login?returnUrl=%2Fadmin%2Fparameters');
  });

  it('authGuard permite navegar cuando hay sesión JWT', () => {
    authService.setSession('header.eyJyb2xlIjoiQURNSU4ifQ.sig');

    const result = TestBed.runInInjectionContext(() => authGuard(dummyRoute, dummyState));

    expect(result).toBeTrue();
  });

  it('roleGuard bloquea rol ALUMNO en rutas restringidas a ADMIN', () => {
    authService.setSession('header.eyJyb2xlIjoiQUxVTU5PIn0.sig');

    const guard = roleGuard(['ADMIN']);
    const result = TestBed.runInInjectionContext(() => guard(dummyRoute, dummyState));

    expect(result instanceof UrlTree).toBeTrue();
    expect((result as UrlTree).toString()).toBe('/dashboard');
  });

  it('roleGuard permite navegar cuando el rol está autorizado', () => {
    authService.setSession('header.eyJyb2xlIjoiQURNSU4ifQ.sig');

    const guard = roleGuard(['ADMIN']);
    const result = TestBed.runInInjectionContext(() => guard(dummyRoute, dummyState));

    expect(result).toBeTrue();
  });
});
