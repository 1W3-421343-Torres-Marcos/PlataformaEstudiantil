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
        subtype: 'ALGORITHMS',
        difficulty: 'BASICO',
        mandatory: true,
        maxRetries: 3,
        languageId: 71,
        starterCode: 'print(input())',
        theoreticalConfig: null,
        testCases: [{ stdin: 'hola', expectedOutput: 'hola', visible: true }],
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
      subtype: 'ALGORITHMS',
      difficulty: 'BASICO',
      mandatory: true,
      maxRetries: 3,
      languageId: 71,
      starterCode: 'print(input())',
      theoreticalConfig: null,
      testCases: [{ stdin: 'hola', expectedOutput: 'hola', visible: true }],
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

    const walletReq = httpMock.expectOne('/api/v1/gamification/courses/c-1/wallet');
    walletReq.flush({
      id: 'w-1',
      courseId: 'c-1',
      studentUserId: 'alu-1',
      legajo: '42101',
      totalXp: 115,
      availableCoins: 100,
      blockedCoins: 0,
      currentLives: 3,
      maxLives: 3,
      historicalLivesLost: 0,
      completedChallengesCount: 1,
      badgesCount: 0,
      recoveryRequired: false,
      walletVersion: 1,
      level: 1,
      maxLevel: 10,
      nextLevelMinXp: 250,
      levelProgressPercent: 46
    });

    expect(component.latestSubmission()?.status).toBe('PASSED');
    expect(component.latestSubmission()?.passedTests).toBe(1);
    expect(component.submissions().length).toBe(1);
  });

  it('activa alerta de recuperación al recibir 409 STUDENT_ZERO_LIVES_LOCKED', () => {
    const fixture = TestBed.createComponent(WorkspaceComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    httpMock.expectOne('/api/v1/academic/challenges').flush([]);
    httpMock.expectOne('/api/v1/academic/challenges/ch-1').flush({
      id: 'ch-1',
      authorUserId: 'prof-1',
      title: 'Eco en Python',
      statementMd: 'Imprime la entrada recibida.',
      category: 'PRACTICAL',
      subtype: 'ALGORITHMS',
      difficulty: 'BASICO',
      mandatory: true,
      maxRetries: 3,
      languageId: 71,
      starterCode: 'print(input())',
      theoreticalConfig: null,
      testCases: [],
      lifeRecoveryPool: false
    });
    httpMock
      .expectOne('/api/v1/academic/courses/c-1/challenges/ch-1/submissions/mine')
      .flush([]);

    component.sourceCode.set('print(42)');
    component.submitSolution();

    const submitReq = httpMock.expectOne('/api/v1/academic/courses/c-1/challenges/ch-1/submit');
    submitReq.flush(
      {
        status: 409,
        error: 'STUDENT_ZERO_LIVES_LOCKED',
        message: 'Sin vidas disponibles',
        correlationId: 'cid-1',
        timestamp: '2026-12-10T13:00:00Z'
      },
      { status: 409, statusText: 'Conflict' }
    );
    fixture.detectChanges();

    expect(component.zeroLivesLocked()).toBeTrue();
    expect(fixture.nativeElement.textContent).toContain('workspace.zeroLives.action');
  });
});
