import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AiAppealResponse,
  AiAppealStatus,
  AiAuditSample,
  AiAuditSampleListResponse,
  AiAuditTranscriptResponse,
  AiEvaluationResponse,
  AuditSampleStatus,
  AiFunctionName,
  AiModelAssignment,
  AiModelAssignmentAudit,
  AiRubricResponse,
  AiSecurityIncident,
  CalibrationResult,
  CourseCalibrationAlert,
  CourseCalibrationResponse,
  CreateAppealRequest,
  CreateGoldenSetCaseRequest,
  GoldenSetCase,
  RagAskResponse,
  RagDocumentView,
  ResolveAppealRequest,
  ReviewAuditSampleRequest,
  TutorChatRequest,
  TutorChatResponse,
  UpdateModelAssignmentRequest
} from '../models/ai.models';

@Injectable({ providedIn: 'root' })
export class AiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/ai';

  listModelAssignments(): Observable<{ items: AiModelAssignment[] }> {
    return this.http.get<{ items: AiModelAssignment[] }>(`${this.baseUrl}/admin/models`);
  }

  updateModelAssignment(
    functionName: AiFunctionName,
    body: UpdateModelAssignmentRequest
  ): Observable<AiModelAssignment> {
    return this.http.put<AiModelAssignment>(`${this.baseUrl}/admin/models/${functionName}`, body);
  }

  listModelAudit(functionName?: AiFunctionName): Observable<{ items: AiModelAssignmentAudit[] }> {
    let params = new HttpParams();
    if (functionName) {
      params = params.set('function_name', functionName);
    }
    return this.http.get<{ items: AiModelAssignmentAudit[] }>(
      `${this.baseUrl}/admin/models/audit`,
      { params }
    );
  }

  sendTutorMessage(req: TutorChatRequest): Observable<TutorChatResponse> {
    return this.http.post<TutorChatResponse>(`${this.baseUrl}/tutor/chat`, req);
  }

  listCourseIncidents(courseId: string): Observable<{ items: AiSecurityIncident[] }> {
    return this.http.get<{ items: AiSecurityIncident[] }>(
      `${this.baseUrl}/courses/${courseId}/incidents`
    );
  }

  acknowledgeIncident(courseId: string, incidentId: string): Observable<AiSecurityIncident> {
    return this.http.post<AiSecurityIncident>(
      `${this.baseUrl}/courses/${courseId}/incidents/${incidentId}/ack`,
      {}
    );
  }

  getActiveRubric(): Observable<AiRubricResponse> {
    return this.http.get<AiRubricResponse>(`${this.baseUrl}/rubrics/active`);
  }

  getEvaluationBySubmission(
    courseId: string,
    submissionId: string
  ): Observable<AiEvaluationResponse> {
    return this.http.get<AiEvaluationResponse>(
      `${this.baseUrl}/courses/${courseId}/evaluations/submission/${submissionId}`
    );
  }

  listMyEvaluations(courseId: string): Observable<{ items: AiEvaluationResponse[] }> {
    return this.http.get<{ items: AiEvaluationResponse[] }>(
      `${this.baseUrl}/courses/${courseId}/evaluations/mine`
    );
  }

  listCourseEvaluations(courseId: string): Observable<{ items: AiEvaluationResponse[] }> {
    return this.http.get<{ items: AiEvaluationResponse[] }>(
      `${this.baseUrl}/courses/${courseId}/evaluations`
    );
  }

  listCoursePendingEvaluations(courseId: string): Observable<{ items: AiEvaluationResponse[] }> {
    return this.http.get<{ items: AiEvaluationResponse[] }>(
      `${this.baseUrl}/courses/${courseId}/evaluations/pending`
    );
  }

  listAllPendingEvaluations(): Observable<{ items: AiEvaluationResponse[] }> {
    return this.http.get<{ items: AiEvaluationResponse[] }>(
      `${this.baseUrl}/admin/evaluations/pending`
    );
  }

  retryDeferredEvaluation(evaluationId: string): Observable<AiEvaluationResponse> {
    return this.http.post<AiEvaluationResponse>(
      `${this.baseUrl}/admin/evaluations/${evaluationId}/retry`,
      {}
    );
  }

  listPlatformGoldenSet(): Observable<{ items: GoldenSetCase[] }> {
    return this.http.get<{ items: GoldenSetCase[] }>(`${this.baseUrl}/admin/golden-set/platform`);
  }

  createPlatformGoldenSet(body: CreateGoldenSetCaseRequest): Observable<GoldenSetCase> {
    return this.http.post<GoldenSetCase>(`${this.baseUrl}/admin/golden-set/platform`, body);
  }

  runPlatformCalibration(): Observable<CalibrationResult> {
    return this.http.post<CalibrationResult>(`${this.baseUrl}/admin/calibrations/platform`, {});
  }

  listCourseGoldenSet(courseId: string): Observable<{ items: GoldenSetCase[] }> {
    return this.http.get<{ items: GoldenSetCase[] }>(
      `${this.baseUrl}/courses/${courseId}/golden-set`
    );
  }

  createCourseGoldenSet(
    courseId: string,
    body: CreateGoldenSetCaseRequest
  ): Observable<GoldenSetCase> {
    return this.http.post<GoldenSetCase>(
      `${this.baseUrl}/courses/${courseId}/golden-set`,
      body
    );
  }

  deleteCourseGoldenSetCase(courseId: string, caseId: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/courses/${courseId}/golden-set/${caseId}`);
  }

  runCourseCalibration(courseId: string): Observable<CalibrationResult> {
    return this.http.post<CalibrationResult>(`${this.baseUrl}/courses/${courseId}/calibrate`, {});
  }

  getCourseCalibration(courseId: string): Observable<CourseCalibrationResponse> {
    return this.http.get<CourseCalibrationResponse>(
      `${this.baseUrl}/courses/${courseId}/calibration`
    );
  }

  getCourseCalibrationAlert(courseId: string): Observable<{ alert: CourseCalibrationAlert | null }> {
    return this.http.get<{ alert: CourseCalibrationAlert | null }>(
      `${this.baseUrl}/courses/${courseId}/calibration-alert`
    );
  }

  listUncalibratedAlerts(windowDays = 7): Observable<{ items: CourseCalibrationAlert[] }> {
    const params = new HttpParams().set('windowDays', String(windowDays));
    return this.http.get<{ items: CourseCalibrationAlert[] }>(
      `${this.baseUrl}/alerts/uncalibrated-courses`,
      { params }
    );
  }

  createAppeal(courseId: string, body: CreateAppealRequest): Observable<AiAppealResponse> {
    return this.http.post<AiAppealResponse>(`${this.baseUrl}/courses/${courseId}/appeals`, body);
  }

  listAppeals(
    courseId: string,
    status?: AiAppealStatus
  ): Observable<{ items: AiAppealResponse[] }> {
    let params = new HttpParams();
    if (status) {
      params = params.set('status', status);
    }
    return this.http.get<{ items: AiAppealResponse[] }>(
      `${this.baseUrl}/courses/${courseId}/appeals`,
      { params }
    );
  }

  resolveAppeal(
    courseId: string,
    appealId: string,
    body: ResolveAppealRequest
  ): Observable<AiAppealResponse> {
    return this.http.post<AiAppealResponse>(
      `${this.baseUrl}/courses/${courseId}/appeals/${appealId}/resolve`,
      body
    );
  }

  listAuditSamples(
    courseId: string,
    status?: AuditSampleStatus
  ): Observable<AiAuditSampleListResponse> {
    let params = new HttpParams();
    if (status) {
      params = params.set('status', status);
    }
    return this.http.get<AiAuditSampleListResponse>(
      `${this.baseUrl}/courses/${courseId}/audit-samples`,
      { params }
    );
  }

  getAuditSampleTranscript(
    courseId: string,
    sampleId: string
  ): Observable<AiAuditTranscriptResponse> {
    return this.http.get<AiAuditTranscriptResponse>(
      `${this.baseUrl}/courses/${courseId}/audit-samples/${sampleId}/transcript`
    );
  }

  reviewAuditSample(
    courseId: string,
    sampleId: string,
    body: ReviewAuditSampleRequest
  ): Observable<AiAuditSample> {
    return this.http.post<AiAuditSample>(
      `${this.baseUrl}/courses/${courseId}/audit-samples/${sampleId}/review`,
      body
    );
  }

  listRagDocuments(courseId: string): Observable<{ items: RagDocumentView[] }> {
    return this.http.get<{ items: RagDocumentView[] }>(
      `${this.baseUrl}/courses/${courseId}/rag/documents`
    );
  }

  ingestRagDocument(
    courseId: string,
    body: { title: string; sourceType: 'SYLLABUS' | 'SLIDES' | 'GUIDE' | 'NOTES'; content: string }
  ): Observable<RagDocumentView> {
    return this.http.post<RagDocumentView>(
      `${this.baseUrl}/courses/${courseId}/rag/documents`,
      body
    );
  }

  deleteRagDocument(courseId: string, documentId: string): Observable<RagDocumentView> {
    return this.http.delete<RagDocumentView>(
      `${this.baseUrl}/courses/${courseId}/rag/documents/${documentId}`
    );
  }

  askRag(courseId: string, question: string): Observable<RagAskResponse> {
    return this.http.post<RagAskResponse>(`${this.baseUrl}/courses/${courseId}/rag/ask`, {
      question
    });
  }
}
