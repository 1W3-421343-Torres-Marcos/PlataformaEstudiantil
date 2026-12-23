import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AdminKpisView,
  ChatAppealView,
  ChatChannelView,
  ChatMessageView,
  ChatModerationQueueView,
  ChatReportView,
  ChatWsTicketView,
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

  issueChatWsTicket(): Observable<ChatWsTicketView> {
    return this.http.post<ChatWsTicketView>(`${this.baseUrl}/chat/ws-ticket`, {});
  }

  listChatChannels(courseId: string): Observable<ChatChannelView[]> {
    return this.http.get<ChatChannelView[]>(`${this.baseUrl}/courses/${courseId}/chat/channels`);
  }

  openDirectChat(courseId: string, targetUserId: string, targetRole: string): Observable<ChatChannelView> {
    return this.http.post<ChatChannelView>(`${this.baseUrl}/courses/${courseId}/chat/dm`, {
      targetUserId,
      targetRole
    });
  }

  listChatMessages(channelId: string): Observable<ChatMessageView[]> {
    return this.http.get<ChatMessageView[]>(`${this.baseUrl}/chat/channels/${channelId}/messages`);
  }

  sendChatMessage(
    channelId: string,
    payload: { content: string; replyToMessageId?: string | null; quoteText?: string | null }
  ): Observable<ChatMessageView> {
    return this.http.post<ChatMessageView>(
      `${this.baseUrl}/chat/channels/${channelId}/messages`,
      payload
    );
  }

  createChatAppeal(channelId: string, messageId: string, reason: string): Observable<ChatAppealView> {
    return this.http.post<ChatAppealView>(`${this.baseUrl}/chat/appeals`, {
      channelId,
      messageId,
      reason
    });
  }

  resolveChatAppeal(
    appealId: string,
    decision: 'APPROVE' | 'REJECT',
    note: string
  ): Observable<ChatAppealView> {
    return this.http.post<ChatAppealView>(`${this.baseUrl}/chat/appeals/${appealId}/resolve`, {
      decision,
      note
    });
  }

  reportChatMessage(channelId: string, messageId: string, reason: string): Observable<ChatReportView> {
    return this.http.post<ChatReportView>(`${this.baseUrl}/chat/messages/${messageId}/report`, {
      channelId,
      reason
    });
  }

  resolveChatReport(
    reportId: string,
    decision: 'KEEP' | 'REMOVE',
    note: string
  ): Observable<ChatReportView> {
    return this.http.post<ChatReportView>(`${this.baseUrl}/chat/reports/${reportId}/resolve`, {
      decision,
      note
    });
  }

  getChatModerationQueue(courseId: string): Observable<ChatModerationQueueView> {
    return this.http.get<ChatModerationQueueView>(
      `${this.baseUrl}/courses/${courseId}/chat/moderation-queue`
    );
  }
}
