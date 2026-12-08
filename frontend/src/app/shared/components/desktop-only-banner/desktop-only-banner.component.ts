import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { ArrowLeft, LucideAngularModule, Monitor } from 'lucide-angular';

@Component({
  selector: 'app-desktop-only-banner',
  standalone: true,
  imports: [RouterLink, TranslatePipe, LucideAngularModule],
  templateUrl: './desktop-only-banner.component.html'
})
export class DesktopOnlyBannerComponent {
  readonly MonitorIcon = Monitor;
  readonly ArrowLeftIcon = ArrowLeft;
}
