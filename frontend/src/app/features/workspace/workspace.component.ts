import { Component } from '@angular/core';
import { TranslatePipe } from '@ngx-translate/core';
import { Code2, LucideAngularModule } from 'lucide-angular';

@Component({
  selector: 'app-workspace',
  standalone: true,
  imports: [TranslatePipe, LucideAngularModule],
  templateUrl: './workspace.component.html'
})
export class WorkspaceComponent {
  readonly CodeIcon = Code2;
}
