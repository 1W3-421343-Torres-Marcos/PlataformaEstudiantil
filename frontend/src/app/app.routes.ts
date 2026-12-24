import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { desktopOnlyGuard } from './core/guards/desktop-only.guard';
import { guidedTourGuard } from './core/guards/guided-tour.guard';
import { roleGuard } from './core/guards/role.guard';
import { surveyGateGuard } from './core/guards/survey-gate.guard';
import { AppShellComponent } from './layout/app-shell/app-shell.component';

export const routes: Routes = [
  {
    path: 'auth/login',
    loadComponent: () => import('./features/auth/login.component').then((m) => m.LoginComponent)
  },
  {
    path: 'auth/register',
    data: { mode: 'register' },
    loadComponent: () =>
      import('./features/auth/register.component').then((m) => m.RegisterComponent)
  },
  {
    path: 'auth/activate',
    data: { mode: 'activate' },
    loadComponent: () =>
      import('./features/auth/register.component').then((m) => m.RegisterComponent)
  },
  {
    path: '',
    component: AppShellComponent,
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      {
        path: 'dashboard',
        loadComponent: () =>
          import('./features/dashboard/dashboard.component').then((m) => m.DashboardComponent)
      },
      {
        path: 'onboarding/tour',
        canActivate: [authGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/onboarding/guided-tour.component').then(
            (m) => m.GuidedTourComponent
          )
      },
      {
        path: 'courses',
        canActivate: [authGuard, guidedTourGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/courses/courses.component').then((m) => m.CoursesComponent)
      },
      {
        path: 'courses/:courseId/tours',
        canActivate: [authGuard, guidedTourGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/tours/course-tours.component').then((m) => m.CourseToursComponent)
      },
      {
        path: 'courses/:courseId/roster',
        canActivate: [authGuard, guidedTourGuard, roleGuard(['ADMIN', 'PROFESOR']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/roster/roster.component').then((m) => m.RosterComponent)
      },
      {
        path: 'courses/:courseId/roadmap',
        canActivate: [authGuard, guidedTourGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/roadmap/roadmap.component').then((m) => m.RoadmapComponent)
      },
      {
        path: 'ranking',
        canActivate: [authGuard],
        loadComponent: () =>
          import('./features/ranking/ranking.component').then((m) => m.RankingComponent)
      },
      {
        path: 'courses/:courseId/ranking',
        canActivate: [authGuard],
        loadComponent: () =>
          import('./features/ranking/ranking.component').then((m) => m.RankingComponent)
      },
      {
        path: 'courses/:courseId/wallet',
        canActivate: [authGuard, guidedTourGuard],
        loadComponent: () =>
          import('./features/wallet/wallet.component').then((m) => m.WalletComponent)
      },
      {
        path: 'courses/:courseId/store',
        canActivate: [authGuard, guidedTourGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/store/store.component').then((m) => m.StoreComponent)
      },
      {
        path: 'courses/:courseId/recovery',
        canActivate: [authGuard, guidedTourGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/recovery/recovery.component').then((m) => m.RecoveryComponent)
      },
      {
        path: 'courses/:courseId/closure',
        canActivate: [authGuard, guidedTourGuard, roleGuard(['ADMIN', 'PROFESOR']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/closure/closure.component').then((m) => m.ClosureComponent)
      },
      {
        path: 'courses/:courseId/ai-calibration',
        canActivate: [authGuard, guidedTourGuard, roleGuard(['ADMIN', 'PROFESOR']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/ai-calibration/course-ai-calibration.component').then(
            (m) => m.CourseAiCalibrationComponent
          )
      },
      {
        path: 'courses/:courseId/ai-audit',
        canActivate: [authGuard, guidedTourGuard, roleGuard(['ADMIN', 'PROFESOR']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/ai-audit/course-ai-audit.component').then(
            (m) => m.CourseAiAuditComponent
          )
      },
      {
        path: 'admin/parameters',
        canActivate: [authGuard, roleGuard(['ADMIN']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/admin/parameters-admin.component').then(
            (m) => m.ParametersAdminComponent
          )
      },
      {
        path: 'admin/ai-models',
        canActivate: [authGuard, roleGuard(['ADMIN']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/admin/ai-admin-models.component').then(
            (m) => m.AiAdminModelsComponent
          )
      },
      {
        path: 'admin/kpis',
        canActivate: [authGuard, roleGuard(['ADMIN']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/admin/admin-kpis.component').then((m) => m.AdminKpisComponent)
      },
      {
        path: 'admin/retention',
        canActivate: [authGuard, roleGuard(['ADMIN']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/admin/admin-retention-and-drift.component').then(
            (m) => m.AdminRetentionAndDriftComponent
          )
      },
      {
        path: 'courses/:courseId/kpis',
        canActivate: [authGuard, roleGuard(['ADMIN', 'PROFESOR']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/kpis/course-kpis.component').then((m) => m.CourseKpisComponent)
      },
      {
        path: 'courses/:courseId/survey',
        canActivate: [authGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/surveys/course-survey-gate.component').then(
            (m) => m.CourseSurveyGateComponent
          )
      },
      {
        path: 'courses/:courseId/my-result',
        canActivate: [authGuard, surveyGateGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/surveys/student-final-result.component').then(
            (m) => m.StudentFinalResultComponent
          )
      },
      {
        path: 'notifications',
        canActivate: [authGuard],
        loadComponent: () =>
          import('./features/notifications/notifications.component').then(
            (m) => m.NotificationsComponent
          )
      },
      {
        path: 'chat',
        canActivate: [authGuard, guidedTourGuard],
        loadComponent: () =>
          import('./features/chat/chat.component').then((m) => m.ChatComponent)
      },
      {
        path: 'courses/:courseId/chat',
        canActivate: [authGuard, guidedTourGuard],
        loadComponent: () =>
          import('./features/chat/chat.component').then((m) => m.ChatComponent)
      },
      {
        path: 'courses/:courseId/auctions',
        canActivate: [authGuard, guidedTourGuard],
        loadComponent: () =>
          import('./features/auctions/auctions.component').then((m) => m.AuctionsComponent)
      },
      {
        path: 'courses/:courseId/llm-practice',
        canActivate: [authGuard, guidedTourGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/llm-practice/llm-practice.component').then(
            (m) => m.LlmPracticeComponent
          )
      },
      {
        path: 'shared-roadmaps',
        canActivate: [authGuard, guidedTourGuard, roleGuard(['ADMIN', 'PROFESOR']), desktopOnlyGuard],
        loadComponent: () =>
          import('./features/shared-roadmaps/shared-roadmaps.component').then(
            (m) => m.SharedRoadmapsComponent
          )
      },
      {
        path: 'courses/:courseId/exams',
        canActivate: [authGuard, guidedTourGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/exams/exam-room.component').then((m) => m.ExamRoomComponent)
      },
      {
        path: 'workspace',
        canActivate: [authGuard, guidedTourGuard, desktopOnlyGuard],
        loadComponent: () =>
          import('./features/workspace/workspace.component').then((m) => m.WorkspaceComponent)
      },
      {
        path: 'desktop-required',
        loadComponent: () =>
          import('./shared/components/desktop-only-banner/desktop-only-banner.component').then(
            (m) => m.DesktopOnlyBannerComponent
          )
      }
    ]
  },
  { path: '**', redirectTo: 'dashboard' }
];
