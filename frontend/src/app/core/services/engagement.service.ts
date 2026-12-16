import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AdminKpisView,
  CourseKpisView,
  CourseSurveyStatusView,
  CreateSurveyPeriodRequest,
  MarkAllReadView,
  NotificationListView,
  NotificationTemplateView,
  NotificationView,
  PendingSurveyView,
  StreamTicketView,
  SubmitSurveyRequest,
  SurveyCompletionView,
  UpdateTemplateRequest
} from '../models/engagement.models';

@Injectable({ providedIn: 'root' })
export class EngagementService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/engagement';

  listPendingSurveys(): Observable<PendingSurveyView[]> {
    return this.http.get<PendingSurveyView[]>(`${this.baseUrl}/surveys/pending`);
  }

  getCourseSurveyStatus(courseId: string): Observable<CourseSurveyStatusView> {
    return this.http.get<CourseSurveyStatusView>(
      `${this.baseUrl}/courses/${courseId}/surveys/closing/status`
    );
  }

  submitSurvey(surveyPeriodId: string, payload: SubmitSurveyRequest): Observable<SurveyCompletionView> {
    return this.http.post<SurveyCompletionView>(
      `${this.baseUrl}/surveys/${surveyPeriodId}/submit`,
      payload
    );
  }

  declineSurvey(surveyPeriodId: string): Observable<SurveyCompletionView> {
    return this.http.post<SurveyCompletionView>(
      `${this.baseUrl}/surveys/${surveyPeriodId}/decline`,
      {}
    );
  }

  createPlatformSurveyPeriod(payload: CreateSurveyPeriodRequest): Observable<PendingSurveyView> {
    return this.http.post<PendingSurveyView>(`${this.baseUrl}/admin/survey-periods`, payload);
  }

  getCourseKpis(courseId: string): Observable<CourseKpisView> {
    return this.http.get<CourseKpisView>(`${this.baseUrl}/courses/${courseId}/kpis`);
  }

  getAdminKpis(periodCode?: string): Observable<AdminKpisView> {
    const query = periodCode?.trim()
      ? `?periodCode=${encodeURIComponent(periodCode.trim())}`
      : '';
    return this.http.get<AdminKpisView>(`${this.baseUrl}/admin/kpis${query}`);
  }

  issueStreamTicket(): Observable<StreamTicketView> {
    return this.http.post<StreamTicketView>(`${this.baseUrl}/notifications/stream-ticket`, {});
  }

  listNotifications(limit = 30): Observable<NotificationListView> {
    return this.http.get<NotificationListView>(`${this.baseUrl}/notifications?limit=${limit}`);
  }

  markNotificationRead(notificationId: string): Observable<NotificationView> {
    return this.http.patch<NotificationView>(
      `${this.baseUrl}/notifications/${notificationId}/read`,
      {}
    );
  }

  markAllNotificationsRead(): Observable<MarkAllReadView> {
    return this.http.post<MarkAllReadView>(`${this.baseUrl}/notifications/read-all`, {});
  }

  listCourseTemplates(courseId: string): Observable<NotificationTemplateView[]> {
    return this.http.get<NotificationTemplateView[]>(
      `${this.baseUrl}/courses/${courseId}/notification-templates`
    );
  }

  upsertCourseTemplate(
    courseId: string,
    eventType: string,
    payload: UpdateTemplateRequest
  ): Observable<NotificationTemplateView> {
    return this.http.put<NotificationTemplateView>(
      `${this.baseUrl}/courses/${courseId}/notification-templates/${encodeURIComponent(eventType)}`,
      payload
    );
  }
}
