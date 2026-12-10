import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { UserRole } from '../models/iam.models';
import { AuthService } from '../services/auth.service';

export function roleGuard(allowedRoles: UserRole[]): CanActivateFn {
  return () => {
    const authService = inject(AuthService);
    const router = inject(Router);
    const currentRole = authService.userRole();

    if (currentRole && allowedRoles.includes(currentRole)) {
      return true;
    }

    return router.createUrlTree(['/dashboard']);
  };
}
