import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot, UrlTree, convertToParamMap, provideRouter } from '@angular/router';
import { Observable, isObservable, lastValueFrom } from 'rxjs';
import { routes } from '../../app.routes';
import { AuthService } from '../services/auth.service';
import { desktopOnlyGuard } from './desktop-only.guard';
import { surveyGateGuard } from './survey-gate.guard';

describe('surveyGateGuard y rutas F4.4', () => {
  let httpMock: HttpTestingController;
  let authStub: { userRole: jasmine.Spy };

  beforeEach(() => {
    authStub = { userRole: jasmine.createSpy('userRole').and.returnValue('ALUMNO') };
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authStub }
      ]
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  async function resolveGuardResult(courseId: string): Promise<boolean | UrlTree> {
    const route = { paramMap: convertToParamMap({ courseId }) } as ActivatedRouteSnapshot;
    const state = { url: `/courses/${courseId}/my-result` } as RouterStateSnapshot;
    const out = TestBed.runInInjectionContext(() => surveyGateGuard(route, state));
    if (isObservable(out)) {
      return lastValueFrom(out as Observable<boolean | UrlTree>);
    }
    return out as boolean | UrlTree;
  }

  it('redirige al alumno a /courses/:courseId/survey cuando el gate esta pendiente', async () => {
    const promise = resolveGuardResult('c-9');
    httpMock.expectOne('/api/v1/engagement/courses/c-9/surveys/closing/status').flush({
      courseId: 'c-9',
      surveyPeriodId: 'p-1',
      surveyRequired: true,
      gateSatisfied: false,
      completionStatus: null
    });

    const result = await promise;
    expect(result instanceof UrlTree).toBeTrue();
    expect((result as UrlTree).toString()).toBe('/courses/c-9/survey');
  });

  it('habilita /my-result cuando el gate ya fue satisfecho', async () => {
    const promise = resolveGuardResult('c-9');
    httpMock.expectOne('/api/v1/engagement/courses/c-9/surveys/closing/status').flush({
      courseId: 'c-9',
      surveyPeriodId: 'p-1',
      surveyRequired: true,
      gateSatisfied: true,
      completionStatus: 'DECLINED'
    });

    const result = await promise;
    expect(result).toBeTrue();
  });

  it('mantiene /notifications accesible en movil sin desktopOnlyGuard', () => {
    const shellChildren = routes.find((r) => r.path === '')?.children ?? [];
    const notificationsRoute = shellChildren.find((r) => r.path === 'notifications');
    const myResultRoute = shellChildren.find((r) => r.path === 'courses/:courseId/my-result');

    expect(notificationsRoute).toBeDefined();
    expect(notificationsRoute?.canActivate ?? []).not.toContain(desktopOnlyGuard);
    expect(myResultRoute?.canActivate ?? []).toContain(surveyGateGuard);
    expect(myResultRoute?.canActivate ?? []).toContain(desktopOnlyGuard);
  });
});
