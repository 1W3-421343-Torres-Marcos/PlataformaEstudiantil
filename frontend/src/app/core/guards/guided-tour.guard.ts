import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { GuidedTourService } from '../services/guided-tour.service';

export const guidedTourGuard: CanActivateFn = (_route, state) => {
  const tourService = inject(GuidedTourService);
  const router = inject(Router);

  return tourService.getMandatoryStatus().pipe(
    map((status) => {
      if (status.canOperate) {
        return true;
      }
      // Alumno sin curso activo aun necesita acceder a /courses para unirse por codigo
      if (
        status.status === 'ROLE_DONE_AWAITING_REWARD_COURSE' &&
        (state.url === '/courses' || state.url.startsWith('/courses?'))
      ) {
        return true;
      }
      return router.createUrlTree(['/onboarding/tour']);
    }),
    catchError(() => of(router.createUrlTree(['/onboarding/tour'])))
  );
};
