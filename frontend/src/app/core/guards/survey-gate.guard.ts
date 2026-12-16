import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { AuthService } from '../services/auth.service';
import { EngagementService } from '../services/engagement.service';

export const surveyGateGuard: CanActivateFn = (route) => {
  const authService = inject(AuthService);
  const engagementService = inject(EngagementService);
  const router = inject(Router);

  if (authService.userRole() !== 'ALUMNO') {
    return true;
  }

  const courseId = route.paramMap.get('courseId');
  if (!courseId) {
    return true;
  }

  return engagementService.getCourseSurveyStatus(courseId).pipe(
    map((status) => {
      if (status.surveyRequired && !status.gateSatisfied) {
        return router.createUrlTree(['/courses', courseId, 'survey']);
      }
      return true;
    }),
    catchError(() => of(true))
  );
};
