import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { CourseKpisComponent } from './course-kpis.component';

describe('CourseKpisComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CourseKpisComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTranslateService({ defaultLanguage: 'es' }),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ courseId: 'c-kpi' }) } }
        }
      ]
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('oculta KPI-01 bajo PAR-18 y reporta abstenciones por separado', () => {
    const fixture = TestBed.createComponent(CourseKpisComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/v1/engagement/courses/c-kpi/kpis').flush({
      courseId: 'c-kpi',
      courseTitle: 'Curso KPI',
      courseStatus: 'ACTIVE',
      gradesConfirmed: true,
      enrolledCount: 8,
      kpi01CourseCsat: {
        kpiCode: 'KPI-01',
        csatVisible: false,
        hiddenReason: 'INSUFFICIENT_RESPONSES',
        minRequiredResponses: 5,
        completedCount: 4,
        abstentionsCount: 3,
        globalAverage: null,
        dim1Average: null,
        dim2Average: null,
        dim3Average: null,
        comments: []
      },
      kpi03SurveyCompliance: {
        eligibleCount: 8,
        completedCount: 4,
        abstentionsCount: 3,
        responseRatePercent: 87.5,
        effectiveAnswerPercent: 50,
        abstentionPercent: 37.5
      },
      kpi04MandatoryCompletion: {
        mandatoryChallengesCount: 2,
        mandatoryCompletions: 8,
        challengesSubmitted: 10,
        challengesCompleted: 8,
        challengesFailed: 2,
        mandatoryCompletionPercent: 50,
        submissionPassRatePercent: 80
      },
      kpi05AcademicOutcomes: {
        totalGraded: 8,
        promocionadoCount: 4,
        regularCount: 2,
        noRegularCount: 1,
        abandonoCount: 1,
        promotionRatePercent: 50,
        regularityOrBetterPercent: 75
      },
      kpi06RetentionRecovery: {
        retentionRatePercent: 87.5,
        zeroLivesEpisodes: 2,
        lifeRecoveriesCompleted: 1,
        recoverySuccessPercent: 50
      },
      kpi07AiAutonomyIntegrity: {
        aiEvaluationsCount: 5,
        averageAiModifierPercent: 6.5,
        jailbreakIncidentsCount: 1,
        cleanActivityPercent: 80
      }
    });
    httpMock.expectOne('/api/v1/engagement/courses/c-kpi/notification-templates').flush([]);

    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const notice = el.querySelector('[data-testid="kpi01-hidden-notice"]');
    expect(notice).not.toBeNull();
    expect(notice?.textContent).toContain('4 / 5');
    expect(el.textContent).toContain('3');
  });
});
