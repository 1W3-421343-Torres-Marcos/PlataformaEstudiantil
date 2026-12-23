import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  Award,
  BarChart3,
  Bell,
  BookOpen,
  ClipboardCheck,
  Code2,
  Coins,
  Cpu,
  Heart,
  HeartPulse,
  LayoutDashboard,
  LogIn,
  LogOut,
  LucideAngularModule,
  Menu,
  MessageSquare,
  ShieldCheck,
  SlidersHorizontal,
  Sparkles,
  Trophy
} from 'lucide-angular';
import { AuthService } from '../../core/services/auth.service';
import { GamificationService } from '../../core/services/gamification.service';
import { GuidedTourService } from '../../core/services/guided-tour.service';
import { NotificationSseService } from '../../core/services/notification-sse.service';

@Component({
  selector: 'app-shell',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TranslatePipe, LucideAngularModule],
  templateUrl: './app-shell.component.html'
})
export class AppShellComponent {
  private readonly authService = inject(AuthService);
  private readonly gamificationService = inject(GamificationService);
  private readonly guidedTourService = inject(GuidedTourService);
  private readonly notificationSseService = inject(NotificationSseService);
  private readonly router = inject(Router);

  readonly sidebarCollapsed = signal(false);

  readonly isAuthenticated = this.authService.isAuthenticated;
  readonly profile = this.authService.profile;
  readonly userRole = this.authService.userRole;
  readonly activeCourse = this.authService.activeCourse;
  readonly activeWallet = this.gamificationService.activeWallet;
  readonly unreadNotificationsCount = this.notificationSseService.unreadCount;
  readonly isAdmin = computed(() => this.userRole() === 'ADMIN');
  readonly isStudent = computed(() => this.userRole() === 'ALUMNO');
  readonly isManager = computed(() => {
    const r = this.userRole();
    return r === 'ADMIN' || r === 'PROFESOR';
  });

  readonly MenuIcon = Menu;
  readonly DashboardIcon = LayoutDashboard;
  readonly CoursesIcon = BookOpen;
  readonly ChatIcon = MessageSquare;
  readonly ParametersIcon = SlidersHorizontal;
  readonly AiModelsIcon = Cpu;
  readonly AiCalibrationIcon = ShieldCheck;
  readonly CodeIcon = Code2;
  readonly BellIcon = Bell;
  readonly BarChartIcon = BarChart3;
  readonly AwardIcon = Award;
  readonly XpIcon = Sparkles;
  readonly CoinsIcon = Coins;
  readonly HeartIcon = Heart;
  readonly RecoveryIcon = HeartPulse;
  readonly TrophyIcon = Trophy;
  readonly ClosureIcon = ClipboardCheck;
  readonly LoginIcon = LogIn;
  readonly LogoutIcon = LogOut;

  constructor() {
    effect(() => {
      const authed = this.isAuthenticated();
      const courseId = this.activeCourse()?.id;
      const role = this.userRole();
      if (authed && courseId && role === 'ALUMNO') {
        untracked(() => this.gamificationService.refreshActiveWallet(courseId));
      } else {
        untracked(() => this.gamificationService.clearActiveWallet());
      }
    });

    effect(() => {
      const authed = this.isAuthenticated();
      if (authed) {
        untracked(() => this.notificationSseService.connect());
      } else {
        untracked(() => this.notificationSseService.disconnect());
      }
    });
  }

  toggleSidebar(): void {
    this.sidebarCollapsed.update((open) => !open);
  }

  logout(): void {
    this.authService.logout();
    this.gamificationService.clearActiveWallet();
    this.guidedTourService.clear();
    this.notificationSseService.disconnect();
    void this.router.navigate(['/auth/login']);
  }
}
