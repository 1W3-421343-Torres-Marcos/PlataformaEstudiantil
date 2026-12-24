import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, catchError, of, tap } from 'rxjs';
import {
  AuctionView,
  AuctionWsTicketView,
  CourseClosureOverviewView,
  CourseLevelsView,
  CourseRankingView,
  EquipmentView,
  LedgerEntryView,
  PurchaseResultView,
  StoreCatalogView,
  StudentBadgeView,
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

  listBadges(courseId: string): Observable<StudentBadgeView[]> {
    return this.http.get<StudentBadgeView[]>(`${this.baseUrl}/courses/${courseId}/badges`);
  }

  setBadgeFeatured(courseId: string, badgeCode: string, featured: boolean): Observable<StudentBadgeView> {
    return this.http.put<StudentBadgeView>(
      `${this.baseUrl}/courses/${courseId}/badges/${encodeURIComponent(badgeCode)}/featured`,
      { featured }
    );
  }

  getStoreCatalog(courseId: string): Observable<StoreCatalogView> {
    return this.http.get<StoreCatalogView>(`${this.baseUrl}/courses/${courseId}/store`);
  }

  purchaseStoreItem(
    courseId: string,
    itemType: 'EXTRA_LIFE' | 'LIFE_SHIELD',
    autoEquip = true
  ): Observable<PurchaseResultView> {
    return this.http.post<PurchaseResultView>(`${this.baseUrl}/courses/${courseId}/store/purchase`, {
      itemType,
      autoEquip
    });
  }

  listEquipment(courseId: string): Observable<EquipmentView[]> {
    return this.http.get<EquipmentView[]>(`${this.baseUrl}/courses/${courseId}/equipment`);
  }

  equipItem(courseId: string, equipmentId: string): Observable<EquipmentView> {
    return this.http.post<EquipmentView>(
      `${this.baseUrl}/courses/${courseId}/equipment/${equipmentId}/equip`,
      {}
    );
  }

  issueAuctionWsTicket(): Observable<AuctionWsTicketView> {
    return this.http.post<AuctionWsTicketView>(`${this.baseUrl}/auctions/ws-ticket`, {});
  }

  listAuctions(courseId: string): Observable<AuctionView[]> {
    return this.http.get<AuctionView[]>(`${this.baseUrl}/courses/${courseId}/auctions`);
  }

  createAuction(
    courseId: string,
    body: { itemType: 'EXTRA_LIFE' | 'LIFE_SHIELD'; title: string; description?: string; minBidCoins: number; durationMinutes: number }
  ): Observable<AuctionView> {
    return this.http.post<AuctionView>(`${this.baseUrl}/courses/${courseId}/auctions`, body);
  }

  placeAuctionBid(courseId: string, auctionId: string, amountCoins: number): Observable<AuctionView> {
    return this.http.post<AuctionView>(
      `${this.baseUrl}/courses/${courseId}/auctions/${auctionId}/bids`,
      { amountCoins }
    );
  }

  closeAuction(courseId: string, auctionId: string): Observable<AuctionView> {
    return this.http.post<AuctionView>(
      `${this.baseUrl}/courses/${courseId}/auctions/${auctionId}/close`,
      {}
    );
  }

  cancelAuction(courseId: string, auctionId: string): Observable<AuctionView> {
    return this.http.post<AuctionView>(
      `${this.baseUrl}/courses/${courseId}/auctions/${auctionId}/cancel`,
      {}
    );
  }
}
