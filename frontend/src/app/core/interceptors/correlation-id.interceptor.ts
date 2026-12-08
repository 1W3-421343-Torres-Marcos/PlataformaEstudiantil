import { HttpInterceptorFn } from '@angular/common/http';

export const CORRELATION_ID_HEADER = 'X-Correlation-Id';

function generateCorrelationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `cp-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`;
}

export const correlationIdInterceptor: HttpInterceptorFn = (req, next) => {
  const isBackendCall = req.url.startsWith('/api') || req.url.startsWith('/actuator');
  if (!isBackendCall || req.headers.has(CORRELATION_ID_HEADER)) {
    return next(req);
  }

  const cloned = req.clone({
    setHeaders: {
      [CORRELATION_ID_HEADER]: generateCorrelationId()
    }
  });
  return next(cloned);
};
