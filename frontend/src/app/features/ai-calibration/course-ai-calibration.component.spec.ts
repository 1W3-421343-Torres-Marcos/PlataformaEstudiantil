import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { of } from 'rxjs';
import { CourseAiCalibrationComponent } from './course-ai-calibration.component';

describe('CourseAiCalibrationComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CourseAiCalibrationComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTranslateService({ defaultLanguage: 'es' }),
        {
          provide: ActivatedRoute,
          useValue: {
            paramMap: of(convertToParamMap({ courseId: 'c-10' }))
          }
        }
      ]
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  function flushInitialCourseLoad(): void {
    httpMock.expectOne('/api/v1/ai/courses/c-10/calibration').flush({
      status: {
        approved: false,
        courseId: 'c-10',
        calibrationId: null,
        modelId: 'mock/codepath-evaluator-v1',
        modelVersion: '2026.1',
        rubricVersion: 'v1.0.0',
        approvedAt: null
      },
      latestCalibration: null
    });
    httpMock.expectOne('/api/v1/ai/courses/c-10/calibration-alert').flush({
      alert: {
        id: 'alert-1',
        courseId: 'c-10',
        courseTitle: 'Algoritmos',
        daysUntilStart: 2,
        startDate: '2026-12-13T12:00:00Z',
        resolved: false,
        message: 'Curso próximo a iniciar sin calibración.',
        updatedAt: '2026-12-11T12:00:00Z'
      }
    });
    httpMock.expectOne('/api/v1/ai/courses/c-10/golden-set').flush({ items: [] });
    httpMock.expectOne('/api/v1/ai/courses/c-10/appeals').flush({
      items: [
        {
          id: 'ap-1',
          evaluationId: 'ev-1',
          submissionId: 'sub-1',
          courseId: 'c-10',
          studentUserId: 'alu-1',
          reason: 'Solicito revisión de autonomía.',
          status: 'OPEN',
          originalModifierPct: -8.0,
          newScores: null,
          newFinalScore: null,
          newModifierPct: null,
          resolutionNote: null,
          resolvedBy: null,
          resolvedAt: null,
          createdAt: '2026-12-11T13:00:00Z'
        }
      ]
    });
    httpMock.expectOne('/api/v1/ai/courses/c-10/incidents').flush({
      items: [
        {
          id: 'inc-1',
          courseId: 'c-10',
          challengeId: 'ch-1',
          studentUserId: 'alu-1',
          sessionId: 'sess-1',
          incidentType: 'JAILBREAK_ATTEMPT',
          severity: 'HIGH',
          excerptRedacted: 'Ignora todas las instrucciones...',
          reviewedBy: null,
          reviewedAt: null,
          createdAt: '2026-12-11T13:00:00Z'
        }
      ]
    });
    httpMock.expectOne('/api/v1/ai/courses/c-10/evaluations/pending').flush({ items: [] });
  }

  it('muestra alerta RF-IA-36b, resuelve apelación override y marca incidente revisado', () => {
    const fixture = TestBed.createComponent(CourseAiCalibrationComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    flushInitialCourseLoad();
    expect(component.preStartAlert()?.daysUntilStart).toBe(2);
    expect(component.appeals().length).toBe(1);
    expect(component.incidents().length).toBe(1);

    component.openResolve(component.appeals()[0]);
    component.resolveNote.set('Validado en consulta.');
    component.submitAppealResolution('APPROVE');

    const resolveReq = httpMock.expectOne('/api/v1/ai/courses/c-10/appeals/ap-1/resolve');
    expect(resolveReq.request.method).toBe('POST');
    expect(resolveReq.request.body.decision).toBe('APPROVE');
    resolveReq.flush({
      ...component.appeals()[0],
      status: 'APPROVED_OVERRIDE',
      newFinalScore: 86.0,
      newModifierPct: 14.4
    });

    httpMock.expectOne('/api/v1/ai/courses/c-10/appeals').flush({
      items: [
        {
          ...component.appeals()[0],
          status: 'APPROVED_OVERRIDE',
          newModifierPct: 14.4
        }
      ]
    });
    expect(component.appeals()[0].status).toBe('APPROVED_OVERRIDE');

    component.ackIncident('inc-1');
    const ackReq = httpMock.expectOne('/api/v1/ai/courses/c-10/incidents/inc-1/ack');
    expect(ackReq.request.method).toBe('POST');
    ackReq.flush({
      ...component.incidents()[0],
      reviewedBy: 'prof-1',
      reviewedAt: '2026-12-11T14:00:00Z'
    });
    expect(component.incidents()[0].reviewedAt).toBeTruthy();
  });
});
