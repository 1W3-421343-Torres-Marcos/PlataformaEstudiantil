import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ChallengeView,
  CourseRoadmapView,
  CourseTemplateView,
  CourseView,
  CreateChallengeRequest,
  CreateCourseRequest,
  CreateFromTemplateRequest,
  CreateNodeRequest,
  CreateSectionRequest,
  CsvImportReport,
  EnrollmentView,
  InviteCodeView,
  RoadmapBestPracticeView,
  RoadmapLayoutUpdateRequest,
  RoadmapNodeView,
  RoadmapSectionView,
  RosterEntryRequest,
  RosterEntryView,
  StudentCourseEnrollmentView,
  SubmissionView,
  SubmitRequest,
  UpdateSectionRuleRequest
} from '../models/academic.models';

@Injectable({ providedIn: 'root' })
export class AcademicService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/academic';

  listTemplates(): Observable<CourseTemplateView[]> {
    return this.http.get<CourseTemplateView[]>(`${this.baseUrl}/templates`);
  }

  listMyCourses(): Observable<CourseView[]> {
    return this.http.get<CourseView[]>(`${this.baseUrl}/courses/mine`);
  }

  createCourse(payload: CreateCourseRequest): Observable<CourseView> {
    return this.http.post<CourseView>(`${this.baseUrl}/courses`, payload);
  }

  createCourseFromTemplate(payload: CreateFromTemplateRequest): Observable<CourseView> {
    return this.http.post<CourseView>(`${this.baseUrl}/courses/from-template`, payload);
  }

  activateCourse(courseId: string): Observable<CourseView> {
    return this.http.post<CourseView>(`${this.baseUrl}/courses/${courseId}/activate`, {});
  }

  archiveCourse(courseId: string): Observable<CourseView> {
    return this.http.post<CourseView>(`${this.baseUrl}/courses/${courseId}/archive`, {});
  }

  regenerateInviteCode(courseId: string): Observable<InviteCodeView> {
    return this.http.post<InviteCodeView>(
      `${this.baseUrl}/courses/${courseId}/invite-code/regenerate`,
      {}
    );
  }

  listRoster(courseId: string): Observable<RosterEntryView[]> {
    return this.http.get<RosterEntryView[]>(`${this.baseUrl}/courses/${courseId}/roster`);
  }

  addRosterEntry(courseId: string, payload: RosterEntryRequest): Observable<RosterEntryView> {
    return this.http.post<RosterEntryView>(`${this.baseUrl}/courses/${courseId}/roster`, payload);
  }

  deactivateRosterEntry(courseId: string, entryId: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/courses/${courseId}/roster/${entryId}`);
  }

  importRosterCsvFile(courseId: string, file: File): Observable<CsvImportReport> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<CsvImportReport>(
      `${this.baseUrl}/courses/${courseId}/roster/import`,
      formData
    );
  }

  importRosterCsvText(courseId: string, csvContent: string): Observable<CsvImportReport> {
    return this.http.post<CsvImportReport>(
      `${this.baseUrl}/courses/${courseId}/roster/import-text`,
      { csvContent }
    );
  }

  joinCourse(inviteCode: string): Observable<EnrollmentView> {
    return this.http.post<EnrollmentView>(`${this.baseUrl}/enrollments/join`, { inviteCode });
  }

  listMyEnrollments(): Observable<StudentCourseEnrollmentView[]> {
    return this.http.get<StudentCourseEnrollmentView[]>(`${this.baseUrl}/enrollments/mine`);
  }

  listPendingEnrollments(courseId: string): Observable<EnrollmentView[]> {
    return this.http.get<EnrollmentView[]>(
      `${this.baseUrl}/courses/${courseId}/enrollments/pending`
    );
  }

  approvePendingViaRoster(courseId: string, enrollmentId: string): Observable<EnrollmentView> {
    return this.http.post<EnrollmentView>(
      `${this.baseUrl}/courses/${courseId}/enrollments/${enrollmentId}/approve-roster`,
      {}
    );
  }

  grantEnrollmentException(
    courseId: string,
    enrollmentId: string,
    reason: string
  ): Observable<EnrollmentView> {
    return this.http.post<EnrollmentView>(
      `${this.baseUrl}/courses/${courseId}/enrollments/${enrollmentId}/exception`,
      { reason }
    );
  }

  getRoadmap(courseId: string): Observable<CourseRoadmapView> {
    return this.http.get<CourseRoadmapView>(`${this.baseUrl}/courses/${courseId}/roadmap`);
  }

  addRoadmapSection(
    courseId: string,
    payload: CreateSectionRequest
  ): Observable<RoadmapSectionView> {
    return this.http.post<RoadmapSectionView>(
      `${this.baseUrl}/courses/${courseId}/roadmap/sections`,
      payload
    );
  }

  updateRoadmapSection(
    courseId: string,
    sectionId: string,
    payload: UpdateSectionRuleRequest
  ): Observable<RoadmapSectionView> {
    return this.http.put<RoadmapSectionView>(
      `${this.baseUrl}/courses/${courseId}/roadmap/sections/${sectionId}`,
      payload
    );
  }

  updateRoadmapLayout(
    courseId: string,
    payload: RoadmapLayoutUpdateRequest
  ): Observable<CourseRoadmapView> {
    return this.http.put<CourseRoadmapView>(
      `${this.baseUrl}/courses/${courseId}/roadmap/layout`,
      payload
    );
  }

  getRoadmapBestPractices(courseId: string): Observable<RoadmapBestPracticeView[]> {
    return this.http.get<RoadmapBestPracticeView[]>(
      `${this.baseUrl}/courses/${courseId}/roadmap/best-practices`
    );
  }

  addRoadmapNode(
    courseId: string,
    sectionId: string,
    payload: CreateNodeRequest
  ): Observable<RoadmapNodeView> {
    return this.http.post<RoadmapNodeView>(
      `${this.baseUrl}/courses/${courseId}/roadmap/sections/${sectionId}/nodes`,
      payload
    );
  }

  deactivateRoadmapNode(courseId: string, sectionId: string, nodeId: string): Observable<void> {
    return this.http.delete<void>(
      `${this.baseUrl}/courses/${courseId}/roadmap/sections/${sectionId}/nodes/${nodeId}`
    );
  }

  listChallenges(): Observable<ChallengeView[]> {
    return this.http.get<ChallengeView[]>(`${this.baseUrl}/challenges`);
  }

  getChallenge(challengeId: string): Observable<ChallengeView> {
    return this.http.get<ChallengeView>(`${this.baseUrl}/challenges/${challengeId}`);
  }

  createChallenge(payload: CreateChallengeRequest): Observable<ChallengeView> {
    return this.http.post<ChallengeView>(`${this.baseUrl}/challenges`, payload);
  }

  submitChallenge(
    courseId: string,
    challengeId: string,
    payload: SubmitRequest
  ): Observable<SubmissionView> {
    return this.http.post<SubmissionView>(
      `${this.baseUrl}/courses/${courseId}/challenges/${challengeId}/submit`,
      payload
    );
  }

  listMySubmissions(courseId: string, challengeId: string): Observable<SubmissionView[]> {
    return this.http.get<SubmissionView[]>(
      `${this.baseUrl}/courses/${courseId}/challenges/${challengeId}/submissions/mine`
    );
  }

  nextLifeRecovery(courseId: string): Observable<ChallengeView> {
    return this.http.post<ChallengeView>(`${this.baseUrl}/courses/${courseId}/life-recovery/next`, {});
  }

  submitLifeRecovery(courseId: string, payload: SubmitRequest): Observable<SubmissionView> {
    return this.http.post<SubmissionView>(
      `${this.baseUrl}/courses/${courseId}/life-recovery/submit`,
      payload
    );
  }

  generateLlmChallenge(
    courseId: string,
    payload: import('../models/academic.models').GenerateLlmChallengeRequest
  ): Observable<import('../models/academic.models').LlmChallengeView> {
    return this.http.post<import('../models/academic.models').LlmChallengeView>(
      `${this.baseUrl}/courses/${courseId}/llm-challenges/generate`,
      payload
    );
  }

  listMyLlmChallenges(
    courseId: string
  ): Observable<{ items: import('../models/academic.models').LlmChallengeView[] }> {
    return this.http.get<{ items: import('../models/academic.models').LlmChallengeView[] }>(
      `${this.baseUrl}/courses/${courseId}/llm-challenges/mine`
    );
  }

  listSharedRoadmaps(
    includePending = false
  ): Observable<{ items: import('../models/academic.models').SharedRoadmapView[] }> {
    return this.http.get<{ items: import('../models/academic.models').SharedRoadmapView[] }>(
      `${this.baseUrl}/shared-roadmaps?includePending=${includePending}`
    );
  }

  proposeSharedRoadmap(payload: {
    sourceCourseId: string;
    title: string;
    description?: string;
  }): Observable<import('../models/academic.models').SharedRoadmapView> {
    return this.http.post<import('../models/academic.models').SharedRoadmapView>(
      `${this.baseUrl}/shared-roadmaps`,
      payload
    );
  }

  moderateSharedRoadmap(
    templateId: string,
    payload: { decision: 'APPROVED' | 'REJECTED'; note?: string }
  ): Observable<import('../models/academic.models').SharedRoadmapView> {
    return this.http.post<import('../models/academic.models').SharedRoadmapView>(
      `${this.baseUrl}/shared-roadmaps/${templateId}/moderate`,
      payload
    );
  }

  importSharedRoadmap(
    templateId: string,
    targetCourseId: string
  ): Observable<{ templateId: string; targetCourseId: string; importedSections: number }> {
    return this.http.post<{
      templateId: string;
      targetCourseId: string;
      importedSections: number;
    }>(`${this.baseUrl}/shared-roadmaps/${templateId}/import`, { targetCourseId });
  }

  listCourseExams(
    courseId: string
  ): Observable<{ items: import('../models/academic.models').ExamView[] }> {
    return this.http.get<{ items: import('../models/academic.models').ExamView[] }>(
      `${this.baseUrl}/courses/${courseId}/exams`
    );
  }

  createCourseExam(
    courseId: string,
    payload: {
      title: string;
      description?: string;
      startsAt: string;
      endsAt: string;
      challengeIds: string[];
    }
  ): Observable<import('../models/academic.models').ExamView> {
    return this.http.post<import('../models/academic.models').ExamView>(
      `${this.baseUrl}/courses/${courseId}/exams`,
      payload
    );
  }
}
