import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { of } from 'rxjs';
import { routes } from '../../app.routes';
import { desktopOnlyGuard } from '../../core/guards/desktop-only.guard';
import { ClosureComponent } from './closure.component';

describe('ClosureComponent y DesktopOnlyGuard F2', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ClosureComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTranslateService({ defaultLanguage: 'es' }),
        {
          provide: ActivatedRoute,
          useValue: { paramMap: of(convertToParamMap({ courseId: 'c-2' })) }
        }
      ]
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('carga grilla de cierre, aplica sugeridos y confirma estados finales', () => {
    const fixture = TestBed.createComponent(ClosureComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    httpMock.expectOne('/api/v1/gamification/courses/c-2/closure').flush({
      courseId: 'c-2',
      courseTitle: 'Curso Cierre',
      courseStatus: 'ACTIVE',
      confirmed: false,
      confirmedBy: null,
      confirmedAt: null,
      totalStudents: 1,
      pendingCount: 1,
      students: [
        {
          position: 1,
          studentUserId: 'stu-1',
          legajo: '42101',
          email: 'alu1@codepath.edu.ar',
          totalXp: 1200,
          level: 3,
          historicalLivesLost: 0,
          completedMandatoryCount: 2,
          totalMandatoryCount: 2,
          zone: 'P90',
          promotionCandidate: true,
          suggestedStatus: 'PROMOCIONADO',
          finalAcademicStatus: null,
          confirmedBy: null,
          confirmedAt: null
        }
      ]
    });
    httpMock.expectOne('/api/v1/gamification/courses/c-2/levels').flush({
      courseId: 'c-2',
      thresholds: [0, 250, 600],
      custom: false
    });

    component.applySuggestedToPending();
    component.confirmClosure();

    const putReq = httpMock.expectOne('/api/v1/gamification/courses/c-2/closure');
    expect(putReq.request.method).toBe('PUT');
    expect(putReq.request.body).toEqual({
      grades: [{ studentUserId: 'stu-1', finalAcademicStatus: 'PROMOCIONADO' }]
    });

    putReq.flush({
      courseId: 'c-2',
      courseTitle: 'Curso Cierre',
      courseStatus: 'ACTIVE',
      confirmed: true,
      confirmedBy: 'prof-1',
      confirmedAt: '2026-12-10T14:00:00Z',
      totalStudents: 1,
      pendingCount: 0,
      students: []
    });

    expect(component.overview()?.confirmed).toBeTrue();
    expect(component.actionSuccessKey()).toBe('closure.messages.confirmedSuccess');
  });

  it('mantiene ranking y wallet habilitados en móvil mientras recovery y closure exigen desktopOnlyGuard', () => {
    const shellChildren = routes.find((r) => r.path === '')?.children ?? [];
    const rankingRoute = shellChildren.find((r) => r.path === 'courses/:courseId/ranking');
    const walletRoute = shellChildren.find((r) => r.path === 'courses/:courseId/wallet');
    const recoveryRoute = shellChildren.find((r) => r.path === 'courses/:courseId/recovery');
    const closureRoute = shellChildren.find((r) => r.path === 'courses/:courseId/closure');

    expect(rankingRoute?.canActivate).not.toContain(desktopOnlyGuard);
    expect(walletRoute?.canActivate).not.toContain(desktopOnlyGuard);
    expect(recoveryRoute?.canActivate).toContain(desktopOnlyGuard);
    expect(closureRoute?.canActivate).toContain(desktopOnlyGuard);
  });
});
