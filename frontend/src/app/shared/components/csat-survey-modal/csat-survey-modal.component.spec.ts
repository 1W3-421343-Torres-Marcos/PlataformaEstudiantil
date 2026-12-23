import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideTranslateService } from '@ngx-translate/core';
import { CsatSurveyModalComponent } from './csat-survey-modal.component';

describe('CsatSurveyModalComponent', () => {
  let httpMock: HttpTestingController;

  const sampleSurvey = {
    surveyPeriodId: 'per-1',
    surveyKind: 'COURSE_CLOSING' as const,
    targetScopeId: 'c-1',
    title: 'Encuesta de cierre Algoritmos',
    opensAt: '2026-12-16T00:00:00Z',
    closesAt: null
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CsatSurveyModalComponent],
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

  it('exige comentario obligatorio ante 1 o 5 estrellas y permite enviar 3 estrellas sin comentario', () => {
    const fixture = TestBed.createComponent(CsatSurveyModalComponent);
    fixture.componentRef.setInput('survey', sampleSurvey);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp.setScore(1, 5);
    comp.setScore(2, 4);
    comp.setScore(3, 4);
    comp.submit();

    expect(comp.validationErrorKey()).toBe('surveys.validation.extremeCommentRequired');
    httpMock.expectNone('/api/v1/engagement/surveys/per-1/submit');

    comp.setScore(1, 3);
    let emittedStatus: unknown = null;
    comp.completed.subscribe((res) => (emittedStatus = res.status));
    comp.submit();

    const req = httpMock.expectOne('/api/v1/engagement/surveys/per-1/submit');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({
      dim1Score: 3,
      dim2Score: 4,
      dim3Score: 4,
      commentText: null
    });
    req.flush({
      surveyPeriodId: 'per-1',
      surveyKind: 'COURSE_CLOSING',
      status: 'COMPLETED',
      gateSatisfied: true,
      recordedAt: '2026-12-16T12:00:00Z'
    });

    expect(emittedStatus).toBe('COMPLETED');
  });

  it('permite declinar con Prefiero no responder', () => {
    const fixture = TestBed.createComponent(CsatSurveyModalComponent);
    fixture.componentRef.setInput('survey', sampleSurvey);
    fixture.detectChanges();

    let emittedGate = false;
    fixture.componentInstance.completed.subscribe((res) => (emittedGate = res.gateSatisfied));
    fixture.componentInstance.decline();

    const req = httpMock.expectOne('/api/v1/engagement/surveys/per-1/decline');
    expect(req.request.method).toBe('POST');
    req.flush({
      surveyPeriodId: 'per-1',
      surveyKind: 'COURSE_CLOSING',
      status: 'DECLINED',
      gateSatisfied: true,
      recordedAt: '2026-12-16T12:00:00Z'
    });

    expect(emittedGate).toBeTrue();
  });

  it('muestra alerta de reescritura sin boton de apelacion ante SURVEY_COMMENT_MODERATION_BLOCKED', () => {
    const fixture = TestBed.createComponent(CsatSurveyModalComponent);
    fixture.componentRef.setInput('survey', sampleSurvey);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp.setScore(1, 1);
    comp.setScore(2, 4);
    comp.setScore(3, 4);
    comp.commentText.set('Texto rechazado por moderacion');
    comp.submit();

    const req = httpMock.expectOne('/api/v1/engagement/surveys/per-1/submit');
    req.flush(
      { error: 'SURVEY_COMMENT_MODERATION_BLOCKED', message: 'Reescribi tu comentario' },
      { status: 422, statusText: 'Unprocessable Entity' }
    );
    fixture.detectChanges();

    expect(comp.moderationBlocked()).toBeTrue();
    expect(comp.dim1Score()).toBe(1);
    expect(comp.commentText()).toBe('Texto rechazado por moderacion');
    const alert = fixture.nativeElement.querySelector('[data-testid="survey-moderation-alert"]');
    expect(alert).not.toBeNull();
    expect(fixture.nativeElement.textContent.toLowerCase()).not.toContain('apelar comentario');
  });
});
