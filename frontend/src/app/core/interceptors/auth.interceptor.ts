import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { AuthService } from '../services/auth.service';

const PUBLIC_AUTH_PREFIXES = ['/api/v1/iam/auth/', '/api/v1/iam/register'];

function isPublicAuthUrl(url: string): boolean {
  return PUBLIC_AUTH_PREFIXES.some((prefix) => url.startsWith(prefix));
}

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const authService = inject(AuthService);
  const router = inject(Router);

  const isApiCall = req.url.startsWith('/api/');
  const isPublic = isPublicAuthUrl(req.url);
  const token = authService.accessToken();

  const requestToSend =
    isApiCall && !isPublic && token && !req.headers.has('Authorization')
      ? req.clone({
          setHeaders: {
            Authorization: `Bearer ${token}`
          }
        })
      : req;

  return next(requestToSend).pipe(
    catchError((error: unknown) => {
      if (
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        isApiCall &&
        !isPublic
      ) {
        authService.logout();
        void router.navigate(['/auth/login']);
      }
      return throwError(() => error);
    })
  );
};
