import { CourseStatus } from './academic.models';

export type RankingZone = 'P90' | 'NEUTRAL' | 'P10';

export type FinalAcademicStatus = 'PROMOCIONADO' | 'REGULAR' | 'NO_REGULAR' | 'ABANDONO';

export interface WalletView {
  id: string;
  courseId: string;
  studentUserId: string;
  legajo: string | null;
  totalXp: number;
  availableCoins: number;
  blockedCoins: number;
  currentLives: number;
  maxLives: number;
  historicalLivesLost: number;
  completedChallengesCount: number;
  badgesCount: number;
  recoveryRequired: boolean;
  walletVersion: number;
  level: number;
  maxLevel: number;
  nextLevelMinXp: number | null;
  levelProgressPercent: number;
}

export interface LedgerEntryView {
  id: string;
  courseId: string;
  studentUserId: string;
  sourceEventId: string;
  entryType: string;
  xpDelta: number;
  coinsDelta: number;
  blockedCoinsDelta: number;
  xpBalanceAfter: number;
  coinsBalanceAfter: number;
  referenceId: string | null;
  metadata: Record<string, unknown>;
  createdAt: string;
}

export interface CourseLevelsView {
  courseId: string;
  thresholds: number[];
  custom: boolean;
}

export interface RankingEntryView {
  position: number;
  studentUserId: string | null;
  legajo: string | null;
  email: string | null;
  currentUser: boolean;
  masked: boolean;
  totalXp: number;
  level: number;
  badgesCount: number;
  historicalLivesLost: number;
  completedChallengesCount: number;
  completedMandatoryCount: number;
  totalMandatoryCount: number;
  zone: RankingZone;
  promotionCandidate: boolean;
}

export interface CourseRankingView {
  courseId: string;
  totalStudents: number;
  percentilesActive: boolean;
  cutSize: number;
  totalMandatoryCount: number;
  levelThresholds: number[];
  myRow: RankingEntryView | null;
  entries: RankingEntryView[];
}

export interface StudentGradeInput {
  studentUserId: string;
  finalAcademicStatus: FinalAcademicStatus;
}

export interface ClosureRowView {
  position: number;
  studentUserId: string;
  legajo: string | null;
  email: string | null;
  totalXp: number;
  level: number;
  historicalLivesLost: number;
  completedMandatoryCount: number;
  totalMandatoryCount: number;
  zone: RankingZone;
  promotionCandidate: boolean;
  suggestedStatus: FinalAcademicStatus;
  finalAcademicStatus: FinalAcademicStatus | null;
  confirmedBy: string | null;
  confirmedAt: string | null;
}

export interface CourseClosureOverviewView {
  courseId: string;
  courseTitle: string;
  courseStatus: CourseStatus;
  confirmed: boolean;
  confirmedBy: string | null;
  confirmedAt: string | null;
  totalStudents: number;
  pendingCount: number;
  students: ClosureRowView[];
}

export interface StudentFinalResultView {
  courseId: string;
  gradesConfirmed: boolean;
  surveyGateRequired: boolean;
  surveyGateSatisfied: boolean;
  finalAcademicStatus: FinalAcademicStatus | null;
  confirmedAt: string | null;
}

export interface StudentBadgeView {
  id: string;
  courseId: string;
  studentUserId: string;
  code: string;
  name: string;
  description: string;
  iconKey: string;
  category: string;
  featured: boolean;
  awardedAt: string;
}

export interface StoreCatalogView {
  courseId: string;
  courseStatus: string;
  lifeCostCoins: number;
  shieldCostCoins: number;
  availableCoins: number;
  currentLives: number;
  maxLives: number;
  ownedShieldsCount: number;
  equippedShieldsCount: number;
}

export interface EquipmentView {
  id: string;
  courseId: string;
  equipmentType: 'LIFE_SHIELD' | string;
  status: 'OWNED' | 'EQUIPPED' | 'CONSUMED' | string;
  equippedAt: string | null;
  consumedAt: string | null;
  consumedChallengeId: string | null;
  createdAt: string;
}

export interface PurchaseResultView {
  itemType: string;
  costCoins: number;
  availableCoinsAfter: number;
  currentLivesAfter: number;
  equipment: EquipmentView | null;
}

export interface AuctionWsTicketView {
  ticket: string;
  expiresAt: string;
}

export interface AuctionView {
  id: string;
  courseId: string;
  itemType: 'EXTRA_LIFE' | 'LIFE_SHIELD';
  title: string;
  description: string | null;
  minBidCoins: number;
  highestBidCoins: number;
  highestBidderUserId: string | null;
  status: 'OPEN' | 'CLOSED' | 'CANCELLED';
  endsAt: string;
  winnerUserId: string | null;
  winningBidCoins: number | null;
  closedAt: string | null;
  createdAt: string;
}
