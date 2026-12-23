import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { CourseAiAuditComponent } from './course-ai-audit.component';

describe('CourseAiAuditComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CourseAiAuditComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        provideTranslateService({ defaultLanguage: 'es' }),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: { get: () => 'course-1' } } }
        }
      ]
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('carga cobertura PAR-10, inspecciona transcripcion y permite override auditado', () => {
    const fixture = TestBed.createComponent(CourseAiAuditComponent);
    fixture.detectChanges();

    const listReq = httpMock.expectOne('/api/v1/ai/courses/course-1/audit-samples');
    listReq.flush({
      coverage: {
        completedCount: 10,
        sampledCount: 2,
        targetCount: 1,
        par10Percent: 10,
        p90BorderCount: 1
      },
      items: [
        {
          id: 'sample-1',
          evaluationId: 'eval-1',
          submissionId: 'sub-1',
          courseId: 'course-1',
          studentUserId: 'stu-1',
          samplingReason: 'P90_BORDER',
          par10PercentSnapshot: 10,
          status: 'PENDING_REVIEW',
          originalFinalScore: 80,
          originalModifierPct: 12,
          currentScores: {
            autonomy: 80,
            clarity: 80,
            progression: 80,
            limits: 80,
            efficiency: 80
          },
          reviewedScores: null,
          reviewedFinalScore: null,
          reviewedModifierPct: null,
          reviewNote: null,
          reviewedBy: null,
          reviewedAt: null,
          createdAt: '2026-12-23T12:00:00Z'
        }
      ]
    });
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp.coverage()?.p90BorderCount).toBe(1);
    comp.inspectSample(comp.samples()[0]);

    const trReq = httpMock.expectOne('/api/v1/ai/courses/course-1/audit-samples/sample-1/transcript');
    trReq.flush({
      sampleId: 'sample-1',
      evaluationId: 'eval-1',
      challengeId: 'ch-1',
      studentUserId: 'stu-1',
      sessions: [{ session_id: 's-1', messages: [{ role: 'user', content: 'Hola tutor' }] }]
    });
    fixture.detectChanges();

    comp.note.set('Ajuste por autonomia en borde P90');
    comp.overrideSample();

    const revReq = httpMock.expectOne('/api/v1/ai/courses/course-1/audit-samples/sample-1/review');
    expect(revReq.request.method).toBe('POST');
    expect(revReq.request.body.decision).toBe('OVERRIDE');
    revReq.flush({ ...comp.samples()[0], status: 'OVERRIDDEN', reviewNote: 'Ajuste por autonomia en borde P90' });
    fixture.detectChanges();

    expect(comp.selectedSample()?.status).toBe('OVERRIDDEN');
  });
});
