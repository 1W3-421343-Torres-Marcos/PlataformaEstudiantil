import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { ArrowLeft, Gavel, LucideAngularModule, Shield } from 'lucide-angular';
import { Subscription } from 'rxjs';
import { AuctionView } from '../../core/models/gamification.models';
import { AuctionWsService } from '../../core/services/auction-ws.service';
import { AuthService } from '../../core/services/auth.service';
import { GamificationService } from '../../core/services/gamification.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-auctions',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './auctions.component.html'
})
export class AuctionsComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly authService = inject(AuthService);
  private readonly gamificationService = inject(GamificationService);
  readonly auctionWs = inject(AuctionWsService);

  readonly ArrowLeftIcon = ArrowLeft;
  readonly GavelIcon = Gavel;
  readonly ShieldIcon = Shield;

  private wsSub: Subscription | null = null;
  courseId = '';

  readonly auctions = signal<AuctionView[]>([]);
  readonly bidAmounts = signal<Record<string, number>>({});
  readonly error = signal<ParsedApiError | null>(null);
  readonly bannerKey = signal<string | null>(null);

  readonly newTitle = signal('');
  readonly newItemType = signal<'LIFE_SHIELD' | 'EXTRA_LIFE'>('LIFE_SHIELD');
  readonly newMinBid = signal(200);
  readonly newDurationMinutes = signal(60);

  readonly isStaff = () => {
    const r = this.authService.userRole();
    return r === 'ADMIN' || r === 'PROFESOR';
  };

  ngOnInit(): void {
    this.courseId = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.wsSub = this.auctionWs.updates$.subscribe((updated) => {
      this.auctions.update((list) => {
        const exists = list.some((a) => a.id === updated.id);
        return exists ? list.map((a) => (a.id === updated.id ? updated : a)) : [updated, ...list];
      });
    });
    if (this.courseId) {
      this.loadAuctions();
      this.auctionWs.connect(this.courseId);
    }
  }

  ngOnDestroy(): void {
    this.wsSub?.unsubscribe();
    this.auctionWs.disconnect();
  }

  loadAuctions(): void {
    this.gamificationService.listAuctions(this.courseId).subscribe({
      next: (list) => this.auctions.set(list),
      error: (err: unknown) => this.error.set(parseApiError(err, 'auctions.errors.loadFailed'))
    });
  }

  getBidDraft(auction: AuctionView): number {
    const map = this.bidAmounts();
    if (map[auction.id] !== undefined) {
      return map[auction.id];
    }
    return Math.max(auction.minBidCoins, auction.highestBidCoins + 10);
  }

  setBidDraft(auctionId: string, val: number): void {
    this.bidAmounts.update((m) => ({ ...m, [auctionId]: Number(val) || 0 }));
  }

  createAuction(): void {
    const title = this.newTitle().trim();
    if (title.length < 3) {
      return;
    }
    this.error.set(null);
    this.gamificationService
      .createAuction(this.courseId, {
        itemType: this.newItemType(),
        title,
        minBidCoins: Math.max(1, Number(this.newMinBid()) || 1),
        durationMinutes: Math.max(5, Number(this.newDurationMinutes()) || 60)
      })
      .subscribe({
        next: (created) => {
          this.newTitle.set('');
          this.auctions.update((list) => (list.some((a) => a.id === created.id) ? list : [created, ...list]));
          this.bannerKey.set('auctions.messages.created');
        },
        error: (err: unknown) => this.error.set(parseApiError(err, 'auctions.errors.createFailed'))
      });
  }

  bid(auction: AuctionView): void {
    const amount = this.getBidDraft(auction);
    this.error.set(null);
    this.bannerKey.set(null);
    this.gamificationService.placeAuctionBid(this.courseId, auction.id, amount).subscribe({
      next: (updated) => {
        this.auctions.update((list) => list.map((a) => (a.id === updated.id ? updated : a)));
        this.gamificationService.refreshActiveWallet(this.courseId);
        this.bannerKey.set('auctions.messages.bidPlaced');
      },
      error: (err: unknown) => this.error.set(parseApiError(err, 'auctions.errors.bidFailed'))
    });
  }

  close(auctionId: string): void {
    this.gamificationService.closeAuction(this.courseId, auctionId).subscribe({
      next: (updated) => {
        this.auctions.update((list) => list.map((a) => (a.id === updated.id ? updated : a)));
        this.bannerKey.set('auctions.messages.closed');
      },
      error: (err: unknown) => this.error.set(parseApiError(err, 'auctions.errors.actionFailed'))
    });
  }

  cancel(auctionId: string): void {
    this.gamificationService.cancelAuction(this.courseId, auctionId).subscribe({
      next: (updated) => {
        this.auctions.update((list) => list.map((a) => (a.id === updated.id ? updated : a)));
        this.bannerKey.set('auctions.messages.cancelled');
      },
      error: (err: unknown) => this.error.set(parseApiError(err, 'auctions.errors.actionFailed'))
    });
  }
}
