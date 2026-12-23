import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { TranslateModule } from '@ngx-translate/core';
import { CourseRoadmapView } from '../../../core/models/academic.models';
import { RoadmapCanvasComponent } from './roadmap-canvas.component';

describe('RoadmapCanvasComponent', () => {
  let fixture: ComponentFixture<RoadmapCanvasComponent>;
  let component: RoadmapCanvasComponent;

  const mockRoadmap: CourseRoadmapView = {
    courseId: 'c-1',
    title: 'Algoritmos Visual',
    courseStatus: 'ACTIVE',
    readOnly: false,
    studentXp: 100,
    sections: [
      {
        id: 's-1',
        title: 'Unidad 1',
        description: 'Base',
        orderIndex: 0,
        unlockXpThreshold: 0,
        unlocked: true,
        status: 'AVAILABLE',
        nodes: [],
        posX: 40,
        posY: 80,
        unlockRuleType: 'XP_THRESHOLD'
      },
      {
        id: 's-2',
        title: 'Unidad 2',
        description: 'Badge',
        orderIndex: 1,
        unlockXpThreshold: 0,
        unlocked: false,
        status: 'LOCKED',
        nodes: [],
        posX: 340,
        posY: 80,
        unlockRuleType: 'BADGE',
        unlockBadgeCode: 'ONBOARDING_PIONEER',
        missingConditions: ['BADGE_REQUIRED:ONBOARDING_PIONEER']
      }
    ],
    edges: [{ id: 'e-1', sourceSectionId: 's-1', targetSectionId: 's-2' }]
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RoadmapCanvasComponent, TranslateModule.forRoot()],
      providers: [provideHttpClient()]
    }).compileComponents();

    fixture = TestBed.createComponent(RoadmapCanvasComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('roadmap', mockRoadmap);
    fixture.componentRef.setInput('editable', true);
    fixture.componentRef.setInput('bestPractices', [
      { code: 'SECTION_WITHOUT_NODES', severity: 'WARNING', sectionId: 's-1', params: {} }
    ]);
    fixture.detectChanges();
  });

  it('renders sections, inspector and best practices panel', () => {
    const el: HTMLElement = fixture.nativeElement;
    expect(el.textContent).toContain('Unidad 1');
    expect(el.textContent).toContain('Unidad 2');
    expect(el.textContent).toContain('roadmap.bestPractices.title');

    component.selectSection(mockRoadmap.sections[1]);
    fixture.detectChanges();
    expect(component.editRuleType()).toBe('BADGE');
    expect(component.editBadgeCode()).toBe('ONBOARDING_PIONEER');
  });
});
