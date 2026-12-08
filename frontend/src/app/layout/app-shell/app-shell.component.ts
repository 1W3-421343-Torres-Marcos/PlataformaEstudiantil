import { Component, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  Bell,
  Code2,
  Coins,
  Heart,
  LayoutDashboard,
  LucideAngularModule,
  Menu,
  Sparkles
} from 'lucide-angular';

@Component({
  selector: 'app-shell',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TranslatePipe, LucideAngularModule],
  templateUrl: './app-shell.component.html'
})
export class AppShellComponent {
  readonly sidebarCollapsed = signal(false);

  readonly MenuIcon = Menu;
  readonly DashboardIcon = LayoutDashboard;
  readonly CodeIcon = Code2;
  readonly BellIcon = Bell;
  readonly XpIcon = Sparkles;
  readonly CoinsIcon = Coins;
  readonly HeartIcon = Heart;

  toggleSidebar(): void {
    this.sidebarCollapsed.update((open) => !open);
  }
}
