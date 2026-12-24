import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { Subject } from 'rxjs';
import { AuctionWsService } from '../../core/services/auction-ws.service';
import { AuthService } from '../../core/services/auth.service';
import { AuctionsComponent } from './auctions.component';

describe('AuctionsComponent', () => {
  let httpMock: HttpTestingController;
  const mockWs = {
    state: signal('connected' as const),
    updates$: new Subject(),
    connect: jasmine.createSpy('connect'),
    disconnect: jasmine.createSpy('disconnect')
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AuctionsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        provideTranslateService({ defaultLanguage: 'es' }),
        { provide: AuctionWsService, useValue: mockWs },
        { provide: AuthService, useValue: { userRole: signal('ALUMNO') } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => 'c-1' } } } }
      ]
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('lista subastas en vivo y envia puja atomica', () => {
    const fixture = TestBed.createComponent(AuctionsComponent);
    fixture.detectChanges();

    const listReq = httpMock.expectOne('/api/v1/gamification/courses/c-1/auctions');
    listReq.flush([
      {
        id: 'auc-1',
        courseId: 'c-1',
        itemType: 'LIFE_SHIELD',
        title: 'Escudo dorado',
        description: null,
        minBidCoins: 200,
        highestBidCoins: 300,
        highestBidderUserId: null,
        status: 'OPEN',
        endsAt: '2026-12-24T00:00:00Z',
        winnerUserId: null,
        winningBidCoins: null,
        closedAt: null,
        createdAt: '2026-12-23T22:00:00Z'
      }
    ]);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp.setBidDraft('auc-1', 350);
    comp.bid(comp.auctions()[0]);

    const bidReq = httpMock.expectOne('/api/v1/gamification/courses/c-1/auctions/auc-1/bids');
    expect(bidReq.request.body).toEqual({ amountCoins: 350 });
    bidReq.flush({ ...comp.auctions()[0], highestBidCoins: 350 });

    httpMock.expectOne('/api/v1/gamification/courses/c-1/wallet').flush({});
    expect(comp.auctions()[0].highestBidCoins).toBe(350);
  });
});
