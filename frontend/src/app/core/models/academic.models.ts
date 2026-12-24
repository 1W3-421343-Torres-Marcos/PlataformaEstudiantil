export type CourseStatus = 'DRAFT' | 'ACTIVE' | 'ARCHIVED';

export interface CourseView {
  id: string;
  code: string | null;
  title: string;
  description: string | null;
  templateCode: string | null;
  professorId: string;
  status: CourseStatus;
  inviteCode: string;
}

export interface CourseTemplateView {
  code: string;
  name: string;
  description: string;
  defaultSectionsJson: unknown[];
}

export interface CreateCourseRequest {
  code?: string;
  title: string;
  description?: string;
  templateCode?: string;
}

export interface CreateFromTemplateRequest {
  templateCode: string;
  code?: string;
  title?: string;
  description?: string;
}

export interface InviteCodeView {
  courseId: string;
  inviteCode: string;
  rotatedAt: string;
}

export interface RosterEntryView {
  id: string;
  courseId: string;
  legajo: string;
  email: string;
  active: boolean;
  createdAt: string;
}

export interface RosterEntryRequest {
  legajo: string;
  email: string;
}

export interface CsvRowError {
  lineNumber: number;
  rawLine: string;
  code: string;
  message: string;
}

export interface CsvImportReport {
  processedRows: number;
  importedCount: number;
  duplicateCount: number;
  errors: CsvRowError[];
}

export type EnrollmentStatus = 'VALIDATED' | 'PENDING_ROSTER' | 'EXCEPTION_GRANTED';

export interface EnrollmentView {
  id: string;
  courseId: string;
  studentUserId: string;
  legajo: string;
  email: string;
  status: EnrollmentStatus;
  exceptionReason: string | null;
  exceptionGrantedBy: string | null;
  exceptionGrantedAt: string | null;
  createdAt: string;
}

export interface StudentCourseEnrollmentView {
  enrollmentId: string;
  courseId: string;
  courseCode: string | null;
  courseTitle: string;
  courseStatus: CourseStatus;
  enrollmentStatus: EnrollmentStatus;
  createdAt: string;
}

export interface JoinRequest {
  inviteCode: string;
}

export interface ExceptionRequest {
  reason: string;
}

export type UnlockRuleType = 'XP_THRESHOLD' | 'BADGE' | 'CHALLENGE' | 'DATE' | 'COMPOSITE_ALL';

export interface RoadmapEdgeView {
  id: string;
  sourceSectionId: string;
  targetSectionId: string;
}

export interface RoadmapBestPracticeView {
  code: string;
  severity: 'INFO' | 'WARNING';
  sectionId: string | null;
  params: Record<string, unknown>;
}

export interface RoadmapNodeView {
  id: string;
  challengeId: string | null;
  title: string;
  orderIndex: number;
  mandatory: boolean;
  posX?: number;
  posY?: number;
}

export interface RoadmapSectionView {
  id: string;
  title: string;
  description: string | null;
  orderIndex: number;
  unlockXpThreshold: number;
  unlocked: boolean;
  status: 'AVAILABLE' | 'LOCKED' | string;
  nodes: RoadmapNodeView[];
  posX?: number;
  posY?: number;
  unlockRuleType?: UnlockRuleType;
  unlockBadgeCode?: string | null;
  unlockChallengeId?: string | null;
  unlockDate?: string | null;
  unlockRules?: unknown[];
  missingConditions?: string[];
}

export interface CourseRoadmapView {
  courseId: string;
  title: string;
  courseStatus: CourseStatus;
  readOnly: boolean;
  studentXp: number;
  sections: RoadmapSectionView[];
  edges?: RoadmapEdgeView[];
}

export interface UpdateSectionRuleRequest {
  title: string;
  description?: string | null;
  unlockXpThreshold: number;
  unlockRuleType: UnlockRuleType;
  unlockBadgeCode?: string | null;
  unlockChallengeId?: string | null;
  unlockDate?: string | null;
  unlockRules?: unknown[];
}

export interface RoadmapLayoutUpdateRequest {
  sectionPositions: { sectionId: string; posX: number; posY: number }[];
  edges: { sourceSectionId: string; targetSectionId: string }[];
}

export interface CreateSectionRequest {
  title: string;
  description?: string;
  orderIndex: number;
  unlockXpThreshold?: number | null;
}

export interface CreateNodeRequest {
  challengeId: string | null;
  title: string;
  orderIndex: number;
  mandatory: boolean;
  notificationMessage?: string | null;
}

export type ChallengeCategory = 'THEORETICAL' | 'PRACTICAL';
export type ChallengeDifficulty = 'BASICO' | 'MEDIO' | 'AVANZADO';

export interface ChallengeTestCase {
  stdin?: string;
  expectedOutput?: string;
  visible?: boolean;
}

export interface TheoreticalConfig {
  options?: string[];
  correctIndex?: number;
  expectedAnswer?: string;
  expectedKeywords?: string[];
}

export interface ChallengeView {
  id: string;
  authorUserId: string;
  title: string;
  statementMd: string;
  category: ChallengeCategory;
  subtype: string;
  difficulty: ChallengeDifficulty;
  mandatory: boolean;
  maxRetries: number;
  languageId: number | null;
  starterCode: string | null;
  theoreticalConfig: TheoreticalConfig | null;
  testCases: ChallengeTestCase[] | null;
  lifeRecoveryPool: boolean;
}

export interface CreateChallengeRequest {
  title: string;
  statementMd: string;
  category: ChallengeCategory;
  subtype: string;
  difficulty: ChallengeDifficulty;
  mandatory: boolean;
  maxRetries: number | null;
  languageId: number | null;
  starterCode: string | null;
  theoreticalConfig: TheoreticalConfig | null;
  testCases: ChallengeTestCase[] | null;
  lifeRecoveryPool: boolean;
}

export type SubmissionStatus =
  | 'PENDING'
  | 'PASSED'
  | 'FAILED'
  | 'COMPILE_ERROR'
  | 'RUNTIME_ERROR'
  | 'TIME_LIMIT_EXCEEDED'
  | 'ERROR_SANDBOX';

export interface SubmissionView {
  id: string;
  courseId: string;
  challengeId: string;
  studentUserId: string;
  attemptNumber: number;
  submissionType: ChallengeCategory;
  status: SubmissionStatus;
  passedTests: number;
  totalTests: number;
  executionTimeMs: number | null;
  memoryKb: number | null;
  feedback: unknown;
  lifeLost: boolean;
  createdAt: string;
}

export interface SubmitRequest {
  sourceCode: string | null;
  languageId: number | null;
  theoreticalAnswer: unknown;
}

export type GuidedTourStatus =
  | 'NOT_STARTED'
  | 'GENERAL_DONE'
  | 'ROLE_DONE_AWAITING_REWARD_COURSE'
  | 'AWAITING_REDEMPTION_TOUR'
  | 'COMPLETED';

export interface GuidedTourStatusView {
  userId: string;
  userRole: string;
  status: GuidedTourStatus;
  generalCompleted: boolean;
  roleTourCompleted: boolean;
  requiredSteps: string[];
  completedSteps: string[];
  rewardCourseId: string | null;
  rewardGranted: boolean;
  redemptionTourCompleted: boolean;
  canOperate: boolean;
  requiresRedemptionTour: boolean;
  roleExercisePayload: Record<string, unknown>;
}

export interface RoleStepValidationResult {
  stepKey: string;
  valid: boolean;
  feedbackCode: string;
  progress: GuidedTourStatusView;
}

export type AdditionalTourFormat = 'TEXT' | 'VIDEO' | 'PRESENTATION';

export interface CourseAdditionalTourView {
  id: string;
  courseId: string;
  title: string;
  description: string;
  format: AdditionalTourFormat;
  contentBody: string | null;
  mediaUrl: string | null;
  orderIndex: number;
  completed: boolean;
  updatedAt: string;
}

export interface UpsertCourseTourRequest {
  title: string;
  description: string;
  format: AdditionalTourFormat;
  contentBody: string | null;
  mediaUrl: string | null;
  orderIndex: number;
}

export interface LlmChallengeView {
  id: string;
  courseId: string;
  title: string;
  statementMd: string;
  difficulty: ChallengeDifficulty;
  languageId: number;
  language: string;
  starterCode: string;
  hints: string[];
  modelUsed: string;
  isLlmGenerated: boolean;
}

export interface GenerateLlmChallengeRequest {
  topic: string;
  difficulty: ChallengeDifficulty;
  language: string;
}

export interface SharedRoadmapView {
  id: string;
  sourceCourseId: string;
  proposedBy: string;
  title: string;
  description: string | null;
  status: 'PENDING_MODERATION' | 'APPROVED' | 'REJECTED';
  moderationNote: string | null;
  moderatedAt: string | null;
  sectionCount: number;
  createdAt: string;
}

export interface ExamView {
  id: string;
  courseId: string;
  title: string;
  description: string | null;
  startsAt: string;
  endsAt: string;
  windowStatus: 'UPCOMING' | 'OPEN' | 'CLOSED';
  challengeIds: string[];
  serverNow: string;
}
