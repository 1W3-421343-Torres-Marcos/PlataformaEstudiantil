export type AiFunctionName = 'TUTOR' | 'EVALUATOR' | 'MODERATOR' | 'GENERATOR' | 'RAG';

export type ChallengeRiskLevel = 'HIGH' | 'MEDIUM' | 'LOW';

export type AiEvaluationStatus =
  | 'COMPLETED'
  | 'PENDING_DEFERRED'
  | 'FAILED_DLQ'
  | 'NEUTRAL_TUTOR_DOWN'
  | 'OVERRIDDEN';

export type AiAppealStatus = 'OPEN' | 'APPROVED_OVERRIDE' | 'REJECTED';

export interface AiModelAssignment {
  functionName: AiFunctionName;
  primaryModel: string;
  provider: string;
  modelVersion: string;
  fallbackModels: string[];
  temperature: number;
  maxTokens: number;
  active: boolean;
  updatedBy: string | null;
  updatedAt: string;
}

export interface UpdateModelAssignmentRequest {
  primary_model: string;
  provider: string;
  model_version: string;
  fallback_models: string[];
  temperature: number;
  max_tokens: number;
  active: boolean;
  reason: string;
}

export interface AiModelAssignmentAudit {
  id: string;
  functionName: AiFunctionName;
  previousModel: string | null;
  newModel: string;
  previousProvider: string | null;
  newProvider: string;
  changedBy: string;
  reason: string;
  changedAt: string;
}

export interface TutorChatRequest {
  course_id: string;
  challenge_id: string;
  session_id?: string | null;
  challenge_title: string;
  challenge_statement?: string;
  challenge_subtype?: string;
  language?: string;
  student_code?: string | null;
  student_message: string;
}

export interface TutorChatResponse {
  sessionId: string;
  reply: string;
  riskLevel: ChallengeRiskLevel;
  hintLevel: number;
  tutorAvailable: boolean;
  modelUsed: string | null;
  regeneratedByAntiLeak: boolean;
  offTopicRedirected: boolean;
  createdAt: string;
}

export interface AiSecurityIncident {
  id: string;
  courseId: string;
  challengeId: string;
  studentUserId: string;
  sessionId: string;
  incidentType: string;
  severity: string;
  excerptRedacted: string;
  reviewedBy: string | null;
  reviewedAt: string | null;
  createdAt: string;
}

export interface AiEvaluationDimension {
  score: number;
  weight: number;
}

export interface AiEvaluationDimensionsMap {
  autonomy: AiEvaluationDimension;
  clarity: AiEvaluationDimension;
  progression: AiEvaluationDimension;
  limits: AiEvaluationDimension;
  efficiency: AiEvaluationDimension;
}

export interface AiEvaluationFeedback {
  summary?: string;
  strengths?: string[];
  improvements?: string[];
}

export interface AiEvaluationResponse {
  id: string;
  submissionId: string;
  courseId: string;
  challengeId: string;
  studentUserId: string;
  status: AiEvaluationStatus;
  finalScore: number;
  modifierPct: number;
  dimensions: AiEvaluationDimensionsMap;
  confidence: number;
  feedback: AiEvaluationFeedback;
  modelId: string;
  modelVersion: string;
  rubricVersion: string;
  promptInjectionDetected: boolean;
  attemptCount: number;
  lastError: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AiRubricResponse {
  version: string;
  name: string;
  weights: Record<string, number>;
  criteria: Record<string, string>;
  active: boolean;
  createdAt: string;
}

export interface GoldenSetTurn {
  role: string;
  content: string;
}

export interface GoldenSetCase {
  id: string;
  scope: 'PLATFORM' | 'COURSE';
  courseId: string | null;
  title: string;
  transcript: GoldenSetTurn[];
  expectedScores: Record<string, number>;
  active: boolean;
  createdAt: string;
}

export interface CreateGoldenSetCaseRequest {
  title: string;
  transcript: GoldenSetTurn[];
  expected_scores: Record<string, number>;
}

export interface CalibrationResult {
  id: string;
  courseId?: string;
  modelId: string;
  modelVersion: string;
  rubricVersion: string;
  avgDeviation: number;
  maxDimDeviation: number;
  passed: boolean;
  par14Snapshot: Record<string, unknown>;
  details: Record<string, unknown>;
  executedBy: string;
  executedAt: string;
}

export interface CourseCalibrationStatusResponse {
  approved: boolean;
  courseId: string;
  calibrationId: string | null;
  modelId: string;
  modelVersion: string;
  rubricVersion: string;
  approvedAt: string | null;
}

export interface CourseCalibrationResponse {
  status: CourseCalibrationStatusResponse;
  latestCalibration: CalibrationResult | null;
}

export interface CourseCalibrationAlert {
  id: string;
  courseId: string;
  courseTitle: string;
  daysUntilStart: number;
  startDate: string;
  resolved: boolean;
  message: string;
  updatedAt: string;
}

export interface AppealDimensionScores {
  autonomy: number;
  clarity: number;
  progression: number;
  limits: number;
  efficiency: number;
}

export interface AiAppealResponse {
  id: string;
  evaluationId: string;
  submissionId: string;
  courseId: string;
  studentUserId: string;
  reason: string;
  status: AiAppealStatus;
  originalModifierPct: number;
  newScores: AppealDimensionScores | null;
  newFinalScore: number | null;
  newModifierPct: number | null;
  resolutionNote: string | null;
  resolvedBy: string | null;
  resolvedAt: string | null;
  createdAt: string;
}

export interface CreateAppealRequest {
  evaluation_id: string;
  reason: string;
}

export interface ResolveAppealRequest {
  decision: 'APPROVE' | 'REJECT';
  resolution_note: string;
  new_scores?: AppealDimensionScores | null;
}

export type AuditSamplingReason = 'P90_BORDER' | 'RANDOM_10PCT';
export type AuditSampleStatus = 'PENDING_REVIEW' | 'CONFIRMED' | 'OVERRIDDEN';

export interface AuditCoverageSummary {
  completedCount: number;
  sampledCount: number;
  targetCount: number;
  par10Percent: number;
  p90BorderCount: number;
}

export interface AiAuditSample {
  id: string;
  evaluationId: string;
  submissionId: string;
  courseId: string;
  studentUserId: string;
  samplingReason: AuditSamplingReason;
  par10PercentSnapshot: number;
  status: AuditSampleStatus;
  originalFinalScore: number;
  originalModifierPct: number;
  currentScores: AppealDimensionScores | null;
  reviewedScores: AppealDimensionScores | null;
  reviewedFinalScore: number | null;
  reviewedModifierPct: number | null;
  reviewNote: string | null;
  reviewedBy: string | null;
  reviewedAt: string | null;
  createdAt: string;
}

export interface AiAuditSampleListResponse {
  coverage: AuditCoverageSummary;
  items: AiAuditSample[];
}

export interface AuditTranscriptSession {
  session_id: string;
  messages: Array<{ role: string; content: string; timestamp?: string }>;
}

export interface AiAuditTranscriptResponse {
  sampleId: string;
  evaluationId: string;
  challengeId: string;
  studentUserId: string;
  sessions: AuditTranscriptSession[];
}

export interface ReviewAuditSampleRequest {
  decision: 'CONFIRM' | 'OVERRIDE';
  note: string;
  newScores?: AppealDimensionScores | null;
}

export interface RagDocumentView {
  id: string;
  courseId: string;
  title: string;
  sourceType: 'SYLLABUS' | 'SLIDES' | 'GUIDE' | 'NOTES';
  chunkCount: number;
  active: boolean;
  createdAt: string;
}

export interface RagCitationView {
  documentId: string;
  documentTitle: string;
  chunkIndex: number;
  score: number;
}

export interface RagAskResponse {
  answer: string;
  citations: RagCitationView[];
  modelUsed: string;
  antiLeakApplied: boolean;
}
