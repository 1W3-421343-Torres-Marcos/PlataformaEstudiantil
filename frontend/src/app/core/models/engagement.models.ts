export type SurveyKind = 'COURSE_CLOSING' | 'PLATFORM_30D' | 'PLATFORM_PERIOD';

export type SurveyCompletionStatus = 'COMPLETED' | 'DECLINED';

export interface PendingSurveyView {
  surveyPeriodId: string;
  surveyKind: SurveyKind;
  targetScopeId: string;
  title: string;
  opensAt: string;
  closesAt: string | null;
}

export interface CourseSurveyStatusView {
  courseId: string;
  surveyPeriodId: string | null;
  surveyRequired: boolean;
  gateSatisfied: boolean;
  completionStatus: SurveyCompletionStatus | null;
}

export interface SubmitSurveyRequest {
  dim1Score: number;
  dim2Score: number;
  dim3Score: number;
  commentText?: string | null;
}

export interface SurveyCompletionView {
  surveyPeriodId: string;
  surveyKind: SurveyKind;
  status: SurveyCompletionStatus;
  gateSatisfied: boolean;
  recordedAt: string;
}

export interface CreateSurveyPeriodRequest {
  targetScopeId: string;
  title: string;
  opensAt?: string | null;
  closesAt?: string | null;
}

export interface CsatSummaryView {
  kpiCode: string;
  csatVisible: boolean;
  hiddenReason: 'COURSE_NOT_CLOSED' | 'INSUFFICIENT_RESPONSES' | string | null;
  minRequiredResponses: number;
  completedCount: number;
  abstentionsCount: number;
  globalAverage: number | null;
  dim1Average: number | null;
  dim2Average: number | null;
  dim3Average: number | null;
  comments: string[];
}

export interface SurveyComplianceKpiView {
  eligibleCount: number;
  completedCount: number;
  abstentionsCount: number;
  responseRatePercent: number;
  effectiveAnswerPercent: number;
  abstentionPercent: number;
}

export interface MandatoryCompletionKpiView {
  mandatoryChallengesCount: number;
  mandatoryCompletions: number;
  challengesSubmitted: number;
  challengesCompleted: number;
  challengesFailed: number;
  mandatoryCompletionPercent: number;
  submissionPassRatePercent: number;
}

export interface AcademicOutcomesKpiView {
  totalGraded: number;
  promocionadoCount: number;
  regularCount: number;
  noRegularCount: number;
  abandonoCount: number;
  promotionRatePercent: number;
  regularityOrBetterPercent: number;
}

export interface RetentionRecoveryKpiView {
  retentionRatePercent: number;
  zeroLivesEpisodes: number;
  lifeRecoveriesCompleted: number;
  recoverySuccessPercent: number;
}

export interface AiAutonomyIntegrityKpiView {
  aiEvaluationsCount: number;
  averageAiModifierPercent: number;
  jailbreakIncidentsCount: number;
  cleanActivityPercent: number;
}

export interface CourseKpisView {
  courseId: string;
  courseTitle: string;
  courseStatus: string;
  gradesConfirmed: boolean;
  enrolledCount: number;
  kpi01CourseCsat: CsatSummaryView;
  kpi03SurveyCompliance: SurveyComplianceKpiView;
  kpi04MandatoryCompletion: MandatoryCompletionKpiView;
  kpi05AcademicOutcomes: AcademicOutcomesKpiView;
  kpi06RetentionRecovery: RetentionRecoveryKpiView;
  kpi07AiAutonomyIntegrity: AiAutonomyIntegrityKpiView;
}

export interface AdminKpisView {
  periodCode: string | null;
  totalCourses: number;
  closedCourses: number;
  totalEnrolled: number;
  kpi01GlobalCourseCsat: CsatSummaryView;
  kpi02PlatformCsat: CsatSummaryView;
  kpi03SurveyCompliance: SurveyComplianceKpiView;
  kpi04MandatoryCompletion: MandatoryCompletionKpiView;
  kpi05AcademicOutcomes: AcademicOutcomesKpiView;
  kpi06RetentionRecovery: RetentionRecoveryKpiView;
  kpi07AiAutonomyIntegrity: AiAutonomyIntegrityKpiView;
}

export interface StreamTicketView {
  ticket: string;
  expiresInSeconds: number;
  streamPath: string;
}

export type NotificationSeverity = 'INFO' | 'WARNING' | 'ALERT';

export interface NotificationView {
  id: string;
  courseId: string | null;
  eventType: string;
  severity: NotificationSeverity;
  title: string;
  message: string;
  metadata: Record<string, unknown>;
  read: boolean;
  readAt: string | null;
  createdAt: string;
}

export interface NotificationListView {
  items: NotificationView[];
  unreadCount: number;
}

export interface MarkAllReadView {
  updatedCount: number;
  unreadCount: number;
}

export interface NotificationTemplateView {
  id: string;
  courseId: string | null;
  eventType: string;
  titleTemplate: string;
  bodyTemplate: string;
  enabled: boolean;
  customized: boolean;
  updatedAt: string;
}

export interface UpdateTemplateRequest {
  titleTemplate: string;
  bodyTemplate: string;
  enabled: boolean;
}

export interface ChatWsTicketView {
  ticket: string;
  expiresAt: string;
}

export interface ChatChannelView {
  id: string;
  courseId: string;
  channelType: 'GROUP_ACADEMIC' | 'GROUP_SOCIAL' | 'DM_ACADEMIC' | 'DM_SOCIAL';
  collectionName: 'chat_social' | 'chat_academic';
  title: string;
  participantAId: string | null;
  participantBId: string | null;
  lastSequenceNumber: number;
}

export interface ChatMessageView {
  id: string;
  channelId: string;
  courseId: string;
  collectionName: 'chat_social' | 'chat_academic';
  sequenceNumber: number;
  senderUserId: string;
  senderRole: string;
  content: string;
  replyToMessageId: string | null;
  quoteText: string | null;
  deliveryStatus: 'DELIVERED' | 'BLOCKED_MODERATION' | 'REMOVED';
  blockedByModeration: boolean;
  appealAllowed: boolean;
  moderationSeverity: string;
  moderationCategories: string[];
  createdAt: string;
}

export interface ChatAppealView {
  id: string;
  courseId: string;
  channelId: string;
  messageId: string;
  authorUserId: string;
  reason: string;
  status: 'OPEN' | 'APPROVED' | 'REJECTED';
  resolutionNote: string | null;
  createdAt: string;
  contextMessages: ChatMessageView[];
}

export interface ChatReportView {
  id: string;
  courseId: string;
  channelId: string;
  messageId: string;
  sequenceNumber: number;
  reporterUserId: string;
  reason: string;
  status: 'OPEN' | 'RESOLVED_KEEP' | 'RESOLVED_REMOVE';
  resolutionNote: string | null;
  createdAt: string;
  contextMessages: ChatMessageView[];
}

export interface ChatModerationQueueView {
  courseId: string;
  openAppeals: ChatAppealView[];
  openReports: ChatReportView[];
}
