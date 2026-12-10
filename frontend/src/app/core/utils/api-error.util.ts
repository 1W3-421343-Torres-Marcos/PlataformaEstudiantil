import { HttpErrorResponse } from '@angular/common/http';
import { ApiErrorResponse } from '../models/iam.models';

export interface ParsedApiError {
  code?: string | null;
  i18nKey: string;
  serverMessage: string | null;
  correlationId: string | null;
}

export function parseApiError(error: unknown, fallbackKey = 'errors.generic'): ParsedApiError {
  if (error instanceof HttpErrorResponse) {
    const payload = error.error as Partial<ApiErrorResponse> | null | undefined;
    const code =
      payload && typeof payload.error === 'string' && payload.error.trim().length > 0
        ? payload.error
        : null;
    const serverMessage =
      payload && typeof payload.message === 'string' && payload.message.trim().length > 0
        ? payload.message
        : null;
    const correlationId =
      payload && typeof payload.correlationId === 'string' ? payload.correlationId : null;
    return {
      code,
      i18nKey: error.status === 0 ? 'errors.network' : fallbackKey,
      serverMessage,
      correlationId
    };
  }
  return { code: null, i18nKey: fallbackKey, serverMessage: null, correlationId: null };
}
