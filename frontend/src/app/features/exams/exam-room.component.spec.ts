import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TranslateModule } from '@ngx-translate/core';
import { of } from 'rxjs';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { ExamRoomComponent } from './exam-room.component';

describe('ExamRoomComponent', () => {
  it('renders scheduled exam with server window status', async () => {
    const now = new Date();
    const academicMock = {
      listCourseExams: () =>
        of({
          items: [
            {
              id: 'ex-1',
              courseId: 'c-1',
              title: 'Parcial 1',
              description: null,
              startsAt: new Date(now.getTime() - 60000).toISOString(),
              endsAt: new Date(now.getTime() + 600000).toISOString(),
              windowStatus: 'OPEN' as const,
              challengeIds: [],
              serverNow: now.toISOString()
            }
          ]
        })
    };
    const authMock = { userRole: () => 'ALUMNO' };

    await TestBed.configureTestingModule({
      imports: [ExamRoomComponent, TranslateModule.forRoot()],
      providers: [
        provideRouter([]),
        { provide: AcademicService, useValue: academicMock },
        { provide: AuthService, useValue: authMock }
      ]
    }).compileComponents();

    const fixture = TestBed.createComponent(ExamRoomComponent);
    fixture.componentInstance.courseId.set('c-1');
    fixture.componentInstance.reload();
    fixture.detectChanges();
    expect(fixture.componentInstance.exams().length).toBe(1);
    expect(fixture.componentInstance.exams()[0].windowStatus).toBe('OPEN');
  });
});
