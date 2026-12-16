import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, catchError, of, tap } from 'rxjs';
import {
  CourseClosureOverviewView,
  CourseLevelsView,
  CourseRankingView,
  LedgerEntryView,
  StudentFinalResultView,
  StudentGradeInput,
  WalletView
} from '../models/gamification.models';

@Injectable({ providedIn: 'root' })
export class GamificationService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/gamification';

  readonly activeWallet = signal<WalletView | null>(null);

  getWallet(courseId: string, studentUserId?: string): Observable<WalletView> {
    const query = studentUserId ? `?studentUserId=${encodeURIComponent(studentUserId)}` : '';
    return this.http.get<WalletView>(`${this.baseUrl}/courses/${courseId}/wallet${query}`);
  }

  refreshActiveWallet(courseId: string): void {
    if (!courseId) {
      this.activeWallet.set(null);
      return;
    }
    this.getWallet(courseId)
      .pipe(
        tap((wallet) => this.activeWallet.set(wallet)),
        catchError(() => {
          this.activeWallet.set(null);
          return of(null);
        })
      )
      .subscribe();
  }

  clearActiveWallet(): void {
    this.activeWallet.set(null);
  }

  listLedger(courseId: string, studentUserId?: string): Observable<LedgerEntryView[]> {
    const query = studentUserId ? `?studentUserId=${encodeURIComponent(studentUserId)}` : '';
    return this.http.get<LedgerEntryView[]>(`${this.baseUrl}/courses/${courseId}/ledger${query}`);
  }

  listMyWallets(): Observable<WalletView[]> {
    return this.http.get<WalletView[]>(`${this.baseUrl}/enrollments/wallets`);
  }

  getCourseLevels(courseId: string): Observable<CourseLevelsView> {
    return this.http.get<CourseLevelsView>(`${this.baseUrl}/courses/${courseId}/levels`);
  }

  updateCourseLevels(courseId: string, thresholds: number[]): Observable<CourseLevelsView> {
    return this.http.put<CourseLevelsView>(`${this.baseUrl}/courses/${courseId}/levels`, {
      thresholds
    });
  }

  getCourseRanking(courseId: string): Observable<CourseRankingView> {
    return this.http.get<CourseRankingView>(`${this.baseUrl}/courses/${courseId}/ranking`);
  }

  getClosureOverview(courseId: string): Observable<CourseClosureOverviewView> {
    return this.http.get<CourseClosureOverviewView>(`${this.baseUrl}/courses/${courseId}/closure`);
  }

  getMyClosure(courseId: string): Observable<StudentFinalResultView> {
    return this.http.get<StudentFinalResultView>(`${this.baseUrl}/courses/${courseId}/my-closure`);
  }

  confirmClosure(courseId: string, grades: StudentGradeInput[]): Observable<CourseClosureOverviewView> {
    return this.http.put<CourseClosureOverviewView>(`${this.baseUrl}/courses/${courseId}/closure`, {
      grades
    });
  }

  exportClosureCsv(courseId: string): Observable<Blob> {
    return this.http.get(`${this.baseUrl}/courses/${courseId}/closure/export?format=csv`, {
      responseType: 'blob'
    });
  }

  exportClosureJson(courseId: string): Observable<CourseClosureOverviewView> {
    return this.http.get<CourseClosureOverviewView>(
      `${this.baseUrl}/courses/${courseId}/closure/export?format=json`
    );
  }
}
