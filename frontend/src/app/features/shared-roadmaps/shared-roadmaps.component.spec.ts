import { TestBed } from '@angular/core/testing';
import { TranslateModule } from '@ngx-translate/core';
import { of } from 'rxjs';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { SharedRoadmapsComponent } from './shared-roadmaps.component';

describe('SharedRoadmapsComponent', () => {
  it('loads approved roadmaps and allows admin moderation', async () => {
    const academicMock = {
      listSharedRoadmaps: () =>
        of({
          items: [
            {
              id: 't1',
              sourceCourseId: 'c1',
              proposedBy: 'p1',
              title: 'Plantilla Grafos',
              description: null,
              status: 'PENDING_MODERATION' as const,
              moderationNote: null,
              moderatedAt: null,
              sectionCount: 3,
              createdAt: new Date().toISOString()
            }
          ]
        }),
      listMyCourses: () => of([]),
      moderateSharedRoadmap: () => of({})
    };
    const authMock = { userRole: () => 'ADMIN' };

    await TestBed.configureTestingModule({
      imports: [SharedRoadmapsComponent, TranslateModule.forRoot()],
      providers: [
        { provide: AcademicService, useValue: academicMock },
        { provide: AuthService, useValue: authMock }
      ]
    }).compileComponents();

    const fixture = TestBed.createComponent(SharedRoadmapsComponent);
    fixture.detectChanges();
    expect(fixture.componentInstance.items().length).toBe(1);
    expect(fixture.componentInstance.isAdmin()).toBeTrue();
  });
});
