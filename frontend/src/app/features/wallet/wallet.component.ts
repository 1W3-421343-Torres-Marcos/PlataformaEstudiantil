import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  AlertTriangle,
  Coins,
  Heart,
  HeartPulse,
  History,
  LucideAngularModule,
  RefreshCw,
  Sparkles,
  Trophy
} from 'lucide-angular';
import { LedgerEntryView, StudentBadgeView, WalletView } from '../../core/models/gamification.models';
import { AuthService } from '../../core/services/auth.service';
import { GamificationService } from '../../core/services/gamification.service';
import { ViewportService } from '../../core/services/viewport.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-wallet',
  standalone: true,
  imports: [DatePipe, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './wallet.component.html'
})
export class WalletComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly authService = inject(AuthService);
  private readonly gamificationService = inject(GamificationService);
  private readonly viewportService = inject(ViewportService);

  readonly XpIcon = Sparkles;
  readonly CoinsIcon = Coins;
  readonly HeartIcon = Heart;
  readonly RecoveryIcon = HeartPulse;
  readonly HistoryIcon = History;
  readonly RefreshIcon = RefreshCw;
  readonly AlertIcon = AlertTriangle;
  readonly TrophyIcon = Trophy;

  readonly isDesktop = this.viewportService.isDesktop;
  readonly activeCourse = this.authService.activeCourse;
  readonly courseId = signal<string>('');
  readonly wallet = signal<WalletView | null>(null);
  readonly ledger = signal<LedgerEntryView[]>([]);
  readonly badges = signal<StudentBadgeView[]>([]);
  readonly loading = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);

  ngOnInit(): void {
    this.route.paramMap.subscribe((params) => {
      const id = params.get('courseId') ?? this.activeCourse()?.id ?? '';
      this.courseId.set(id);
      if (id) {
        this.loadData();
      }
    });
  }

  loadData(): void {
    const id = this.courseId();
    if (!id) {
      return;
    }
    this.loading.set(true);
    this.apiError.set(null);

    this.gamificationService.getWallet(id).subscribe({
      next: (w) => {
        this.wallet.set(w);
        this.gamificationService.activeWallet.set(w);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.wallet.set(null);
        this.apiError.set(parseApiError(err, 'wallet.errors.loadFailed'));
        this.loading.set(false);
      }
    });

    this.gamificationService.listLedger(id).subscribe({
      next: (entries) => this.ledger.set(entries),
      error: () => this.ledger.set([])
    });

    this.gamificationService.listBadges(id).subscribe({
      next: (items) => this.badges.set(items),
      error: () => this.badges.set([])
    });
  }

  toggleFeatured(badge: StudentBadgeView): void {
    this.gamificationService.setBadgeFeatured(this.courseId(), badge.code, !badge.featured).subscribe({
      next: (updated) => {
        this.badges.update((list) => list.map((b) => (b.code === updated.code ? updated : b)));
      },
      error: (err: unknown) => this.apiError.set(parseApiError(err))
    });
  }
}
