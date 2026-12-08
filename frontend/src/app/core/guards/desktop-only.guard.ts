import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { ViewportService } from '../services/viewport.service';

export const desktopOnlyGuard: CanActivateFn = (_route, state) => {
  const viewport = inject(ViewportService);
  const router = inject(Router);

  if (viewport.evaluateIsDesktop()) {
    return true;
  }

  return router.createUrlTree(['/desktop-required'], {
    queryParams: { from: state.url }
  });
};
