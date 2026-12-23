import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { Coins, Heart, LucideAngularModule, Shield, ShoppingBag } from 'lucide-angular';
import { EquipmentView, StoreCatalogView } from '../../core/models/gamification.models';
import { GamificationService } from '../../core/services/gamification.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';

@Component({
  selector: 'app-store',
  standalone: true,
  imports: [RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './store.component.html'
})
export class StoreComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly gamificationService = inject(GamificationService);

  readonly BagIcon = ShoppingBag;
  readonly CoinsIcon = Coins;
  readonly HeartIcon = Heart;
  readonly ShieldIcon = Shield;

  readonly courseId = signal('');
  readonly catalog = signal<StoreCatalogView | null>(null);
  readonly equipment = signal<EquipmentView[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);
  readonly successKey = signal<string | null>(null);

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(id);
    if (id) {
      this.reload();
    }
  }

  reload(): void {
    this.loading.set(true);
    this.apiError.set(null);
    this.gamificationService.getStoreCatalog(this.courseId()).subscribe({
      next: (cat) => {
        this.catalog.set(cat);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        this.apiError.set(parseApiError(err));
      }
    });
    this.gamificationService.listEquipment(this.courseId()).subscribe({
      next: (items) => this.equipment.set(items),
      error: () => this.equipment.set([])
    });
  }

  buy(itemType: 'EXTRA_LIFE' | 'LIFE_SHIELD'): void {
    this.busy.set(true);
    this.apiError.set(null);
    this.successKey.set(null);
    this.gamificationService.purchaseStoreItem(this.courseId(), itemType, true).subscribe({
      next: () => {
        this.busy.set(false);
        this.successKey.set('store.purchasedBanner');
        this.gamificationService.refreshActiveWallet(this.courseId());
        this.reload();
      },
      error: (err) => {
        this.busy.set(false);
        this.apiError.set(parseApiError(err));
      }
    });
  }

  equip(itemId: string): void {
    this.busy.set(true);
    this.apiError.set(null);
    this.gamificationService.equipItem(this.courseId(), itemId).subscribe({
      next: () => {
        this.busy.set(false);
        this.successKey.set('store.equippedBanner');
        this.reload();
      },
      error: (err) => {
        this.busy.set(false);
        this.apiError.set(parseApiError(err));
      }
    });
  }
}
