import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { ViewportService } from '../services/viewport.service';
import { desktopOnlyGuard } from './desktop-only.guard';

describe('desktopOnlyGuard', () => {
  let viewportSpy: jasmine.SpyObj<ViewportService>;

  const dummyRoute = {} as ActivatedRouteSnapshot;
  const dummyState = { url: '/workspace' } as RouterStateSnapshot;

  beforeEach(() => {
    viewportSpy = jasmine.createSpyObj<ViewportService>('ViewportService', ['evaluateIsDesktop']);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ViewportService, useValue: viewportSpy }
      ]
    });
  });

  it('permite navegar en viewport de escritorio (>= 1024px)', () => {
    viewportSpy.evaluateIsDesktop.and.returnValue(true);

    const result = TestBed.runInInjectionContext(() => desktopOnlyGuard(dummyRoute, dummyState));

    expect(result).toBeTrue();
  });

  it('bloquea y redirige a /desktop-required en viewport móvil (< 1024px)', () => {
    viewportSpy.evaluateIsDesktop.and.returnValue(false);

    const result = TestBed.runInInjectionContext(() => desktopOnlyGuard(dummyRoute, dummyState));

    expect(result instanceof UrlTree).toBeTrue();
    expect((result as UrlTree).toString()).toBe('/desktop-required?from=%2Fworkspace');
  });
});
