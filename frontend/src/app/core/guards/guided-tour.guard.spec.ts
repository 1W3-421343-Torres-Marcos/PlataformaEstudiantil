import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { of } from 'rxjs';
import { GuidedTourStatusView } from '../models/academic.models';
import { GuidedTourService } from '../services/guided-tour.service';
import { guidedTourGuard } from './guided-tour.guard';

describe('guidedTourGuard', () => {
  const dummyRoute = {} as ActivatedRouteSnapshot;

  function setup(status: Partial<GuidedTourStatusView>) {
    const mockTourService = {
      getMandatoryStatus: jasmine.createSpy().and.returnValue(
        of({
          userId: 'u1',
          userRole: 'ALUMNO',
          status: 'NOT_STARTED',
          generalCompleted: false,
          roleTourCompleted: false,
          requiredSteps: ['GIT_STATUS'],
          completedSteps: [],
          rewardCourseId: null,
          rewardGranted: false,
          redemptionTourCompleted: false,
          canOperate: false,
          requiresRedemptionTour: false,
          roleExercisePayload: {},
          ...status
        })
      )
    };
    TestBed.configureTestingModule({
      providers: [{ provide: GuidedTourService, useValue: mockTourService }]
    });
    return TestBed.inject(Router);
  }

  it('redirects to /onboarding/tour when tour is not completed', (done) => {
    setup({ status: 'NOT_STARTED', canOperate: false });
    const result$ = TestBed.runInInjectionContext(() =>
      guidedTourGuard(dummyRoute, { url: '/workspace' } as RouterStateSnapshot)
    );
    (result$ as import('rxjs').Observable<boolean | UrlTree>).subscribe((res) => {
      expect(res instanceof UrlTree).toBeTrue();
      expect((res as UrlTree).toString()).toBe('/onboarding/tour');
      done();
    });
  });

  it('allows /courses when alumno awaits reward course', (done) => {
    setup({ status: 'ROLE_DONE_AWAITING_REWARD_COURSE', canOperate: false });
    const result$ = TestBed.runInInjectionContext(() =>
      guidedTourGuard(dummyRoute, { url: '/courses' } as RouterStateSnapshot)
    );
    (result$ as import('rxjs').Observable<boolean | UrlTree>).subscribe((res) => {
      expect(res).toBeTrue();
      done();
    });
  });

  it('allows navigation when tour is completed', (done) => {
    setup({ status: 'COMPLETED', canOperate: true });
    const result$ = TestBed.runInInjectionContext(() =>
      guidedTourGuard(dummyRoute, { url: '/workspace' } as RouterStateSnapshot)
    );
    (result$ as import('rxjs').Observable<boolean | UrlTree>).subscribe((res) => {
      expect(res).toBeTrue();
      done();
    });
  });
});
