import { TestBed } from '@angular/core/testing';
import { provideTranslateService } from '@ngx-translate/core';
import { CourseRankingView } from '../../../core/models/gamification.models';
import { RankingTableComponent } from './ranking-table.component';

describe('RankingTableComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RankingTableComponent],
      providers: [provideTranslateService({ defaultLanguage: 'es' })]
    }).compileComponents();
  });

  it('oculta identidad de filas enmascaradas y muestra legajo en top/bottom 3 y fila propia', () => {
    const fixture = TestBed.createComponent(RankingTableComponent);
    const sample: CourseRankingView = {
      courseId: 'c-1',
      totalStudents: 10,
      percentilesActive: true,
      cutSize: 1,
      totalMandatoryCount: 2,
      levelThresholds: [0, 250],
      myRow: {
        position: 5,
        studentUserId: 'me-1',
        legajo: '42005',
        email: 'me@codepath.edu.ar',
        currentUser: true,
        masked: false,
        totalXp: 300,
        level: 2,
        badgesCount: 1,
        historicalLivesLost: 0,
        completedChallengesCount: 3,
        completedMandatoryCount: 2,
        totalMandatoryCount: 2,
        zone: 'NEUTRAL',
        promotionCandidate: false
      },
      entries: [
        {
          position: 1,
          studentUserId: null,
          legajo: '42001',
          email: null,
          currentUser: false,
          masked: false,
          totalXp: 900,
          level: 2,
          badgesCount: 2,
          historicalLivesLost: 0,
          completedChallengesCount: 5,
          completedMandatoryCount: 2,
          totalMandatoryCount: 2,
          zone: 'P90',
          promotionCandidate: true
        },
        {
          position: 4,
          studentUserId: null,
          legajo: null,
          email: null,
          currentUser: false,
          masked: true,
          totalXp: 350,
          level: 2,
          badgesCount: 0,
          historicalLivesLost: 1,
          completedChallengesCount: 2,
          completedMandatoryCount: 1,
          totalMandatoryCount: 2,
          zone: 'NEUTRAL',
          promotionCandidate: false
        },
        {
          position: 5,
          studentUserId: 'me-1',
          legajo: '42005',
          email: 'me@codepath.edu.ar',
          currentUser: true,
          masked: false,
          totalXp: 300,
          level: 2,
          badgesCount: 1,
          historicalLivesLost: 0,
          completedChallengesCount: 3,
          completedMandatoryCount: 2,
          totalMandatoryCount: 2,
          zone: 'NEUTRAL',
          promotionCandidate: false
        }
      ]
    };

    fixture.componentRef.setInput('ranking', sample);
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('42001');
    expect(text).toContain('42005');
    expect(text).toContain('ranking.maskedStudentLabel');
    expect(text).toContain('ranking.promotionShortBadge');
  });

  it('muestra aviso informativo cuando percentilesActive es false (<10 alumnos)', () => {
    const fixture = TestBed.createComponent(RankingTableComponent);
    const sample: CourseRankingView = {
      courseId: 'c-1',
      totalStudents: 9,
      percentilesActive: false,
      cutSize: 0,
      totalMandatoryCount: 1,
      levelThresholds: [0, 250],
      myRow: null,
      entries: []
    };

    fixture.componentRef.setInput('ranking', sample);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('ranking.percentilesInactiveHint');
  });
});
