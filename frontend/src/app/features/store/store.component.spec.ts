import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { TranslateModule } from '@ngx-translate/core';
import { of } from 'rxjs';
import { GamificationService } from '../../core/services/gamification.service';
import { StoreComponent } from './store.component';

describe('StoreComponent', () => {
  let fixture: ComponentFixture<StoreComponent>;
  let component: StoreComponent;

  beforeEach(async () => {
    const mockGamif = {
      getStoreCatalog: jasmine.createSpy().and.returnValue(
        of({
          courseId: 'c1',
          courseStatus: 'ACTIVE',
          lifeCostCoins: 300,
          shieldCostCoins: 500,
          availableCoins: 600,
          currentLives: 2,
          maxLives: 3,
          ownedShieldsCount: 0,
          equippedShieldsCount: 1
        })
      ),
      listEquipment: jasmine.createSpy().and.returnValue(of([])),
      purchaseStoreItem: jasmine.createSpy().and.returnValue(
        of({
          itemType: 'LIFE_SHIELD',
          costCoins: 500,
          availableCoinsAfter: 100,
          currentLivesAfter: 2,
          equipment: null
        })
      ),
      refreshActiveWallet: jasmine.createSpy()
    };

    await TestBed.configureTestingModule({
      imports: [StoreComponent, TranslateModule.forRoot()],
      providers: [
        provideRouter([]),
        { provide: GamificationService, useValue: mockGamif },
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ courseId: 'c1' }) } }
        }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(StoreComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('displays course catalog and executes purchase', () => {
    expect(component.catalog()?.availableCoins).toBe(600);
    component.buy('LIFE_SHIELD');
    expect(component.successKey()).toBe('store.purchasedBanner');
  });
});
