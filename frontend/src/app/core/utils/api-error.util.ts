import { HttpErrorResponse } from '@angular/common/http';
import { ApiErrorResponse } from '../models/iam.models';

export interface ParsedApiError {
  code?: string | null;
  i18nKey: string;
  serverMessage: string | null;
  correlationId: string | null;
}

const AI_ERROR_KEY_MAP: Record<string, string> = {
  AI_RATE_LIMIT_EXCEEDED: 'errors.ai.AI_RATE_LIMIT_EXCEEDED',
  EVALUATOR_FALLBACK_FORBIDDEN: 'errors.ai.EVALUATOR_FALLBACK_FORBIDDEN',
  AI_CALIBRATION_REQUIRED: 'errors.ai.AI_CALIBRATION_REQUIRED',
  PLATFORM_CALIBRATION_REQUIRED: 'errors.ai.PLATFORM_CALIBRATION_REQUIRED',
  GOLDEN_SET_EMPTY: 'errors.ai.GOLDEN_SET_EMPTY',
  PENDING_DEFERRED_AI_SCORES: 'errors.ai.PENDING_DEFERRED_AI_SCORES',
  APPEAL_ALREADY_OPEN: 'errors.ai.APPEAL_ALREADY_OPEN',
  APPEAL_ALREADY_RESOLVED: 'errors.ai.APPEAL_ALREADY_RESOLVED',
  EVALUATION_NOT_APPEALABLE: 'errors.ai.EVALUATION_NOT_APPEALABLE',
  AI_EVALUATION_NOT_FOUND: 'errors.ai.AI_EVALUATION_NOT_FOUND',
  SURVEY_GATE_REQUIRED: 'errors.engagement.SURVEY_GATE_REQUIRED',
  SURVEY_COMMENT_REQUIRED: 'errors.engagement.SURVEY_COMMENT_REQUIRED',
  SURVEY_ALREADY_RECORDED: 'errors.engagement.SURVEY_ALREADY_RECORDED',
  SURVEY_ENROLLMENT_REQUIRED: 'errors.engagement.SURVEY_ENROLLMENT_REQUIRED',
  SURVEY_PERIOD_CLOSED: 'errors.engagement.SURVEY_PERIOD_CLOSED',
  SURVEY_COMMENT_MODERATION_BLOCKED: 'errors.engagement.SURVEY_COMMENT_MODERATION_BLOCKED',
  MODERATION_SERVICE_UNAVAILABLE: 'errors.engagement.MODERATION_SERVICE_UNAVAILABLE',
  CHAT_ATTACHMENTS_FORBIDDEN: 'errors.engagement.CHAT_ATTACHMENTS_FORBIDDEN',
  COURSE_ARCHIVED_CHAT_READ_ONLY: 'errors.engagement.COURSE_ARCHIVED_CHAT_READ_ONLY',
  AGENT_ONLY_IN_ACADEMIC_CHAT: 'errors.engagement.AGENT_ONLY_IN_ACADEMIC_CHAT',
  BID_MUST_EXCEED_CURRENT: 'errors.gamification.BID_MUST_EXCEED_CURRENT',
  INSUFFICIENT_COINS: 'errors.gamification.INSUFFICIENT_COINS',
  COURSE_NOT_CLOSED: 'errors.engagement.COURSE_NOT_CLOSED',
  INSUFFICIENT_RESPONSES: 'errors.engagement.INSUFFICIENT_RESPONSES',
  TEMPLATE_EVENT_UNSUPPORTED: 'errors.engagement.TEMPLATE_EVENT_UNSUPPORTED',
  GUIDED_TOUR_REQUIRED: 'errors.academic.GUIDED_TOUR_REQUIRED',
  GUIDED_TOUR_PREREQUISITE_MISSING: 'errors.academic.GUIDED_TOUR_PREREQUISITE_MISSING',
  INVALID_TOUR_MEDIA_URL: 'errors.academic.INVALID_TOUR_MEDIA_URL',
  LLM_CHALLENGE_NOT_OWNER: 'errors.academic.LLM_CHALLENGE_NOT_OWNER',
  AI_GENERATOR_UNAVAILABLE: 'errors.academic.AI_GENERATOR_UNAVAILABLE',
  EXAM_NOT_STARTED: 'errors.academic.EXAM_NOT_STARTED',
  EXAM_WINDOW_CLOSED: 'errors.academic.EXAM_WINDOW_CLOSED',
  SHARED_ROADMAP_NOT_APPROVED: 'errors.academic.SHARED_ROADMAP_NOT_APPROVED'
};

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
    const mappedAiKey = code ? AI_ERROR_KEY_MAP[code] : undefined;
    return {
      code,
      i18nKey: error.status === 0 ? 'errors.network' : (mappedAiKey ?? fallbackKey),
      serverMessage,
      correlationId
    };
  }
  return { code: null, i18nKey: fallbackKey, serverMessage: null, correlationId: null };
}
