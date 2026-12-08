import { Routes } from '@angular/router';
import { desktopOnlyGuard } from './core/guards/desktop-only.guard';
import { AppShellComponent } from './layout/app-shell/app-shell.component';

export const routes: Routes = [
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
        path: 'workspace',
        canActivate: [desktopOnlyGuard],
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
