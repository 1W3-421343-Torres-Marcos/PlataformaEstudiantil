import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { TranslateModule } from '@ngx-translate/core';
import { AdminRetentionAndDriftComponent } from './admin-retention-and-drift.component';

describe('AdminRetentionAndDriftComponent', () => {
  it('loads retention records and drift checks', async () => {
    await TestBed.configureTestingModule({
      imports: [AdminRetentionAndDriftComponent, TranslateModule.forRoot()],
      providers: [provideHttpClient(), provideHttpClientTesting()]
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminRetentionAndDriftComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/v1/iam/admin/retention').flush({ items: [] });
    httpMock.expectOne('/api/v1/ai/admin/drift/checks').flush({ items: [] });
    expect(fixture.componentInstance.records().length).toBe(0);
    expect(fixture.componentInstance.driftChecks().length).toBe(0);
    httpMock.verify();
  });
});
