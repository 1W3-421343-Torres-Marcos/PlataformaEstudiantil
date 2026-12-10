import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  Bell,
  BookOpen,
  Code2,
  Coins,
  Heart,
  LayoutDashboard,
  LogIn,
  LogOut,
  LucideAngularModule,
  Menu,
  SlidersHorizontal,
  Sparkles
} from 'lucide-angular';
import { AuthService } from '../../core/services/auth.service';

@Component({
  selector: 'app-shell',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TranslatePipe, LucideAngularModule],
  templateUrl: './app-shell.component.html'
})
export class AppShellComponent {
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);

  readonly sidebarCollapsed = signal(false);

  readonly isAuthenticated = this.authService.isAuthenticated;
  readonly profile = this.authService.profile;
  readonly userRole = this.authService.userRole;
  readonly activeCourse = this.authService.activeCourse;
  readonly isAdmin = computed(() => this.userRole() === 'ADMIN');

  readonly MenuIcon = Menu;
  readonly DashboardIcon = LayoutDashboard;
  readonly CoursesIcon = BookOpen;
  readonly ParametersIcon = SlidersHorizontal;
  readonly CodeIcon = Code2;
  readonly BellIcon = Bell;
  readonly XpIcon = Sparkles;
  readonly CoinsIcon = Coins;
  readonly HeartIcon = Heart;
  readonly LoginIcon = LogIn;
  readonly LogoutIcon = LogOut;

  toggleSidebar(): void {
    this.sidebarCollapsed.update((open) => !open);
  }

  logout(): void {
    this.authService.logout();
    void this.router.navigate(['/auth/login']);
  }
}
