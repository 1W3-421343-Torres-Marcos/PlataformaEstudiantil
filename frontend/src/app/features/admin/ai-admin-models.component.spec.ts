import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideTranslateService } from '@ngx-translate/core';
import { AiAdminModelsComponent } from './ai-admin-models.component';

describe('AiAdminModelsComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AiAdminModelsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTranslateService({ defaultLanguage: 'es' })
      ]
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  function flushInitialLoad(): void {
    httpMock.expectOne('/api/v1/ai/admin/models').flush({
      items: [
        {
          functionName: 'EVALUATOR',
          primaryModel: 'mock/codepath-evaluator-v1',
          provider: 'mock',
          modelVersion: '2026.1',
          fallbackModels: [],
          temperature: 0.0,
          maxTokens: 1024,
          active: true,
          updatedBy: null,
          updatedAt: '2026-12-11T12:00:00Z'
        }
      ]
    });
    httpMock.expectOne('/api/v1/ai/admin/models/audit').flush({ items: [] });
    httpMock.expectOne('/api/v1/ai/admin/golden-set/platform').flush({ items: [] });
    httpMock.expectOne('/api/v1/ai/admin/evaluations/pending').flush({
      items: [
        {
          id: 'eval-dlq-1',
          submissionId: 'sub-dlq-1',
          courseId: 'c-1',
          challengeId: 'ch-1',
          studentUserId: 'u-1',
          status: 'FAILED_DLQ',
          finalScore: 0,
          modifierPct: 0,
          dimensions: {
            autonomy: { score: 0, weight: 0.3 },
            clarity: { score: 0, weight: 0.25 },
            progression: { score: 0, weight: 0.2 },
            limits: { score: 0, weight: 0.15 },
            efficiency: { score: 0, weight: 0.1 }
          },
          confidence: 0,
          feedback: {},
          modelId: 'mock/codepath-evaluator-v1',
          modelVersion: '2026.1',
          rubricVersion: 'v1.0.0',
          promptInjectionDetected: false,
          attemptCount: 4,
          lastError: 'Upstream timeout',
          createdAt: '2026-12-11T12:00:00Z',
          updatedAt: '2026-12-11T12:05:00Z'
        }
      ]
    });
  }

  it('carga asignaciones Multi-LLM, ejecuta calibración Nivel 1 y reprocesa DLQ', () => {
    const fixture = TestBed.createComponent(AiAdminModelsComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    flushInitialLoad();
    expect(component.assignments().length).toBe(1);
    expect(component.pendingEvaluations().length).toBe(1);

    component.runPlatformCalibration();
    const calReq = httpMock.expectOne('/api/v1/ai/admin/calibrations/platform');
    expect(calReq.request.method).toBe('POST');
    calReq.flush({
      id: 'cal-1',
      modelId: 'mock/codepath-evaluator-v1',
      modelVersion: '2026.1',
      rubricVersion: 'v1.0.0',
      avgDeviation: 1.2,
      maxDimDeviation: 3.0,
      passed: true,
      par14Snapshot: {},
      details: {},
      executedBy: 'admin-1',
      executedAt: '2026-12-11T15:00:00Z'
    });
    expect(component.calibrationResult()?.passed).toBeTrue();

    component.retryEvaluation('eval-dlq-1');
    const retryReq = httpMock.expectOne('/api/v1/ai/admin/evaluations/eval-dlq-1/retry');
    expect(retryReq.request.method).toBe('POST');
    retryReq.flush({
      id: 'eval-dlq-1',
      status: 'COMPLETED'
    });

    httpMock.expectOne('/api/v1/ai/admin/evaluations/pending').flush({ items: [] });
    expect(component.pendingEvaluations().length).toBe(0);
  });
});
