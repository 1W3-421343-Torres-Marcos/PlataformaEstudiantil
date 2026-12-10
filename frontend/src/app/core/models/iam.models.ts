export type UserRole = 'ADMIN' | 'PROFESOR' | 'ALUMNO';

export interface RegisterRequest {
  firstName: string;
  lastName: string;
  legajo: string;
  email: string;
  username: string;
  password: string;
  role: 'PROFESOR' | 'ALUMNO';
}

export interface RegistrationResult {
  userId: string;
  status: string;
  email: string;
}

export interface ActivateRequest {
  token: string;
}

export interface ActivationResult {
  userId: string;
  username: string;
  status: string;
}

export interface LoginRequest {
  identifier: string;
  password: string;
}

export type LoginChallengeNextStep = 'TOTP_SETUP_REQUIRED' | 'TOTP_REQUIRED';

export interface LoginChallengeResponse {
  nextStep: LoginChallengeNextStep;
  challengeToken: string;
  otpauthUri: string | null;
  manualSecret: string | null;
}

export interface TotpVerifyRequest {
  challengeToken: string;
  code: string;
}

export interface ChangeRequiredPasswordRequest {
  onboardingToken: string;
  newPassword: string;
}

export interface AcceptTermsRequest {
  onboardingToken: string;
  acceptAcademicRetention: boolean;
  acceptSocialChatPurge: boolean;
  acceptAnonymousSurveys: boolean;
  acceptLlmProviders: boolean;
}

export type AuthStepStatus =
  | 'PASSWORD_CHANGE_REQUIRED'
  | 'TERMS_ACCEPTANCE_REQUIRED'
  | 'AUTHENTICATED';

export interface AuthStepResponse {
  status: AuthStepStatus;
  onboardingToken: string | null;
  termsVersion: string | null;
  termsPoints: string[];
  accessToken: string | null;
  expiresInSeconds: number;
  role: UserRole;
  firstLoginCompleted: boolean;
}

export interface UserProfileView {
  id: string;
  username: string;
  email: string;
  firstName: string;
  lastName: string;
  legajo: string | null;
  role: UserRole;
  githubUsername: string | null;
  avatarId: string | null;
  firstLoginCompleted: boolean;
  totpEnabled: boolean;
}

export interface OnboardingRequest {
  githubUsername: string;
  avatarId: string;
}

export interface ParameterView {
  code: string;
  name: string;
  description: string;
  valueType: string;
  value: unknown;
  defaultValue: unknown;
  version: number;
  updatedBy: string | null;
  updatedAt: string;
}

export interface ParameterHistoryView {
  id: string;
  parameterCode: string;
  previousValue: unknown;
  newValue: unknown;
  effectiveFrom: string;
  updatedBy: string;
  version: number;
}

export interface UpdateParameterRequest {
  value: unknown;
}

export interface ApiErrorResponse {
  status: number;
  error: string;
  message: string;
  correlationId: string;
  timestamp: string;
}
