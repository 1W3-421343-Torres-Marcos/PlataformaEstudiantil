import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, of, tap } from 'rxjs';
import {
  CourseAdditionalTourView,
  GuidedTourStatusView,
  RoleStepValidationResult,
  UpsertCourseTourRequest
} from '../models/academic.models';

@Injectable({ providedIn: 'root' })
export class GuidedTourService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/academic';

  readonly tourStatus = signal<GuidedTourStatusView | null>(null);

  getMandatoryStatus(forceRefresh = false): Observable<GuidedTourStatusView> {
    const cached = this.tourStatus();
    if (cached && cached.canOperate && !forceRefresh) {
      return of(cached);
    }
    return this.http
      .get<GuidedTourStatusView>(`${this.baseUrl}/tours/mandatory/status`)
      .pipe(tap((status) => this.tourStatus.set(status)));
  }

  completeGeneral(): Observable<GuidedTourStatusView> {
    return this.http
      .post<GuidedTourStatusView>(`${this.baseUrl}/tours/mandatory/general/complete`, {})
      .pipe(tap((status) => this.tourStatus.set(status)));
  }

  validateRoleStep(
    stepKey: string,
    input: Record<string, unknown>
  ): Observable<RoleStepValidationResult> {
    return this.http
      .post<RoleStepValidationResult>(`${this.baseUrl}/tours/mandatory/role/validate-step`, {
        stepKey,
        input
      })
      .pipe(tap((res) => this.tourStatus.set(res.progress)));
  }

  completeRole(): Observable<GuidedTourStatusView> {
    return this.http
      .post<GuidedTourStatusView>(`${this.baseUrl}/tours/mandatory/role/complete`, {})
      .pipe(tap((status) => this.tourStatus.set(status)));
  }

  completeRedemption(): Observable<GuidedTourStatusView> {
    return this.http
      .post<GuidedTourStatusView>(`${this.baseUrl}/tours/mandatory/redemption/complete`, {})
      .pipe(tap((status) => this.tourStatus.set(status)));
  }

  clear(): void {
    this.tourStatus.set(null);
  }

  listCourseTours(courseId: string): Observable<CourseAdditionalTourView[]> {
    return this.http.get<CourseAdditionalTourView[]>(`${this.baseUrl}/courses/${courseId}/tours`);
  }

  createCourseTour(
    courseId: string,
    payload: UpsertCourseTourRequest
  ): Observable<CourseAdditionalTourView> {
    return this.http.post<CourseAdditionalTourView>(
      `${this.baseUrl}/courses/${courseId}/tours`,
      payload
    );
  }

  deleteCourseTour(courseId: string, tourId: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/courses/${courseId}/tours/${tourId}`);
  }

  completeCourseTour(courseId: string, tourId: string): Observable<CourseAdditionalTourView> {
    return this.http.post<CourseAdditionalTourView>(
      `${this.baseUrl}/courses/${courseId}/tours/${tourId}/complete`,
      {}
    );
  }
}
