import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideTranslateService } from '@ngx-translate/core';
import { TutorPanelComponent } from './tutor-panel.component';

describe('TutorPanelComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TutorPanelComponent],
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

  it('envía consulta al Tutor IA y muestra banner degradado si tutorAvailable=false', () => {
    const fixture = TestBed.createComponent(TutorPanelComponent);
    fixture.componentRef.setInput('courseId', 'c-1');
    fixture.componentRef.setInput('challengeId', 'ch-1');
    fixture.componentRef.setInput('challengeTitle', 'Recursión');
    fixture.detectChanges();

    const component = fixture.componentInstance;
    component.messageInput.set('¿Cómo planteo el caso base?');
    component.sendMessage();

    const req = httpMock.expectOne('/api/v1/ai/tutor/chat');
    expect(req.request.method).toBe('POST');
    req.flush({
      sessionId: 'c-1:ch-1:u-1',
      reply: 'El Tutor de IA no está disponible temporalmente.',
      riskLevel: 'HIGH',
      hintLevel: 1,
      tutorAvailable: false,
      modelUsed: null,
      regeneratedByAntiLeak: false,
      offTopicRedirected: false,
      createdAt: '2026-12-11T15:00:00Z'
    });

    expect(component.tutorAvailable()).toBeFalse();
    expect(component.riskLevel()).toBe('HIGH');
    expect(component.messages().length).toBe(2);
  });

  it('consulta evaluación de 5 dimensiones y envía apelación desde la pestaña de transparencia', () => {
    const fixture = TestBed.createComponent(TutorPanelComponent);
    fixture.componentRef.setInput('courseId', 'c-1');
    fixture.componentRef.setInput('challengeId', 'ch-1');
    fixture.componentRef.setInput('latestSubmissionId', 'sub-1');
    fixture.detectChanges();

    const component = fixture.componentInstance;
    component.selectTab('EVALUATION');

    const evalReq = httpMock.expectOne(
      '/api/v1/ai/courses/c-1/evaluations/submission/sub-1'
    );
    evalReq.flush({
      id: 'eval-1',
      submissionId: 'sub-1',
      courseId: 'c-1',
      challengeId: 'ch-1',
      studentUserId: 'u-1',
      status: 'COMPLETED',
      finalScore: 81.5,
      modifierPct: 12.6,
      dimensions: {
        autonomy: { score: 85, weight: 0.3 },
        clarity: { score: 80, weight: 0.25 },
        progression: { score: 80, weight: 0.2 },
        limits: { score: 85, weight: 0.15 },
        efficiency: { score: 75, weight: 0.1 }
      },
      confidence: 0.91,
      feedback: { summary: 'Buen progreso.' },
      modelId: 'mock/codepath-evaluator-v1',
      modelVersion: '2026.1',
      rubricVersion: 'v1.0.0',
      promptInjectionDetected: false,
      attemptCount: 1,
      lastError: null,
      createdAt: '2026-12-11T15:00:00Z',
      updatedAt: '2026-12-11T15:00:00Z'
    });

    expect(component.dimensionRows().length).toBe(5);
    expect(component.canAppeal()).toBeTrue();

    component.appealReason.set('Resolví el caso base de manera autónoma.');
    component.submitAppeal();

    const appealReq = httpMock.expectOne('/api/v1/ai/courses/c-1/appeals');
    expect(appealReq.request.method).toBe('POST');
    expect(appealReq.request.body).toEqual({
      evaluation_id: 'eval-1',
      reason: 'Resolví el caso base de manera autónoma.'
    });
    appealReq.flush({
      id: 'ap-1',
      evaluationId: 'eval-1',
      submissionId: 'sub-1',
      courseId: 'c-1',
      studentUserId: 'u-1',
      reason: 'Resolví el caso base de manera autónoma.',
      status: 'OPEN',
      originalModifierPct: 12.6,
      newScores: null,
      newFinalScore: null,
      newModifierPct: null,
      resolutionNote: null,
      resolvedBy: null,
      resolvedAt: null,
      createdAt: '2026-12-11T15:05:00Z'
    });

    expect(component.appealSuccess()).toBeTrue();
  });

  it('hace fallback a listMyEvaluations cuando la última entrega es de práctica (404 AI_EVALUATION_NOT_FOUND)', () => {
    const fixture = TestBed.createComponent(TutorPanelComponent);
    fixture.componentRef.setInput('courseId', 'c-1');
    fixture.componentRef.setInput('challengeId', 'ch-1');
    fixture.componentRef.setInput('latestSubmissionId', 'sub-practice-2');
    fixture.detectChanges();

    const component = fixture.componentInstance;
    component.selectTab('EVALUATION');

    const subReq = httpMock.expectOne(
      '/api/v1/ai/courses/c-1/evaluations/submission/sub-practice-2'
    );
    subReq.flush(
      { error: 'AI_EVALUATION_NOT_FOUND', message: 'No existe evaluación para esta entrega.' },
      { status: 404, statusText: 'Not Found' }
    );

    const mineReq = httpMock.expectOne('/api/v1/ai/courses/c-1/evaluations/mine');
    mineReq.flush({
      items: [
        {
          id: 'eval-official-1',
          submissionId: 'sub-official-1',
          courseId: 'c-1',
          challengeId: 'ch-1',
          studentUserId: 'u-1',
          status: 'NEUTRAL_TUTOR_DOWN',
          finalScore: 50,
          modifierPct: 0,
          dimensions: {
            autonomy: { score: 50, weight: 0.3 },
            clarity: { score: 50, weight: 0.25 },
            progression: { score: 50, weight: 0.2 },
            limits: { score: 50, weight: 0.15 },
            efficiency: { score: 50, weight: 0.1 }
          },
          confidence: 1,
          feedback: { summary: 'Score neutro asignado.' },
          modelId: 'mock/codepath-evaluator-v1',
          modelVersion: '2026.1',
          rubricVersion: 'v1.0.0',
          promptInjectionDetected: false,
          attemptCount: 1,
          lastError: null,
          createdAt: '2026-12-14T22:48:00Z',
          updatedAt: '2026-12-14T22:48:00Z'
        }
      ]
    });

    expect(component.apiError()).toBeNull();
    expect(component.evaluation()?.id).toBe('eval-official-1');
    expect(component.evaluation()?.status).toBe('NEUTRAL_TUTOR_DOWN');
    expect(component.canAppeal()).toBeTrue();
  });
});
