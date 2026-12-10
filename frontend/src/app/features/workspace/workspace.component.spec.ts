import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { of } from 'rxjs';
import { WorkspaceComponent } from './workspace.component';

describe('WorkspaceComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [WorkspaceComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTranslateService({ defaultLanguage: 'es' }),
        {
          provide: ActivatedRoute,
          useValue: {
            queryParamMap: of(
              convertToParamMap({
                courseId: 'c-1',
                challengeId: 'ch-1'
              })
            )
          }
        }
      ]
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('carga desafío práctico y muestra resultado Judge0 PASSED tras enviar entrega', () => {
    const fixture = TestBed.createComponent(WorkspaceComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    const listReq = httpMock.expectOne('/api/v1/academic/challenges');
    listReq.flush([
      {
        id: 'ch-1',
        authorUserId: 'prof-1',
        title: 'Eco en Python',
        statementMd: 'Imprime la entrada recibida.',
        category: 'PRACTICAL',
        subtype: 'CODE_EXECUTION',
        difficulty: 'EASY',
        mandatory: true,
        maxRetries: 3,
        languageId: 71,
        starterCode: 'print(input())',
        theoreticalConfig: null,
        testCases: [{ stdin: 'hola', expectedStdout: 'hola', visible: true }],
        lifeRecoveryPool: false
      }
    ]);

    const getChallengeReq = httpMock.expectOne('/api/v1/academic/challenges/ch-1');
    getChallengeReq.flush({
      id: 'ch-1',
      authorUserId: 'prof-1',
      title: 'Eco en Python',
      statementMd: 'Imprime la entrada recibida.',
      category: 'PRACTICAL',
      subtype: 'CODE_EXECUTION',
      difficulty: 'EASY',
      mandatory: true,
      maxRetries: 3,
      languageId: 71,
      starterCode: 'print(input())',
      theoreticalConfig: null,
      testCases: [{ stdin: 'hola', expectedStdout: 'hola', visible: true }],
      lifeRecoveryPool: false
    });

    const submissionsReq = httpMock.expectOne(
      '/api/v1/academic/courses/c-1/challenges/ch-1/submissions/mine'
    );
    submissionsReq.flush([]);

    component.sourceCode.set('print(input().strip())');
    component.submitSolution();

    const submitReq = httpMock.expectOne('/api/v1/academic/courses/c-1/challenges/ch-1/submit');
    expect(submitReq.request.method).toBe('POST');
    expect(submitReq.request.body).toEqual({
      sourceCode: 'print(input().strip())',
      languageId: 71,
      theoreticalAnswer: null
    });

    submitReq.flush({
      id: 'sub-1',
      courseId: 'c-1',
      challengeId: 'ch-1',
      studentUserId: 'alu-1',
      attemptNumber: 1,
      submissionType: 'PRACTICAL',
      status: 'PASSED',
      passedTests: 1,
      totalTests: 1,
      executionTimeMs: 18,
      memoryKb: 3200,
      feedback: { judge0: 'Accepted' },
      lifeLost: false,
      createdAt: '2026-12-09T18:00:00Z'
    });

    expect(component.latestSubmission()?.status).toBe('PASSED');
    expect(component.latestSubmission()?.passedTests).toBe(1);
    expect(component.submissions().length).toBe(1);
  });
});
