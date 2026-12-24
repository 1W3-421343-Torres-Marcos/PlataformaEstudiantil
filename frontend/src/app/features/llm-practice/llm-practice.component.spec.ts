import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TranslateModule } from '@ngx-translate/core';
import { of } from 'rxjs';
import { AcademicService } from '../../core/services/academic.service';
import { LlmPracticeComponent } from './llm-practice.component';

describe('LlmPracticeComponent', () => {
  it('generates and displays a personalized LLM practice challenge', async () => {
    const academicMock = {
      listMyLlmChallenges: () => of({ items: [] }),
      generateLlmChallenge: () =>
        of({
          id: 'c-1',
          courseId: 'course-1',
          title: 'Practica LLM: Pilas',
          statementMd: 'Resuelve el ejercicio.',
          difficulty: 'BASICO' as const,
          languageId: 71,
          language: 'python',
          starterCode: 'print(0)',
          hints: ['Usa una pila'],
          modelUsed: 'mock/generator',
          isLlmGenerated: true
        })
    };

    await TestBed.configureTestingModule({
      imports: [LlmPracticeComponent, TranslateModule.forRoot()],
      providers: [provideRouter([]), { provide: AcademicService, useValue: academicMock }]
    }).compileComponents();

    const fixture = TestBed.createComponent(LlmPracticeComponent);
    const comp = fixture.componentInstance;
    comp.courseId.set('course-1');
    comp.topic.set('Pilas');
    comp.generate();
    fixture.detectChanges();

    expect(comp.items().length).toBe(1);
    expect(comp.selected()?.title).toContain('Pilas');
  });
});
