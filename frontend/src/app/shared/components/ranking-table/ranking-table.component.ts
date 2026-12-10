import { Component, input } from '@angular/core';
import { TranslatePipe } from '@ngx-translate/core';
import { Award, CheckCircle2, Info, Lock, LucideAngularModule, Trophy } from 'lucide-angular';
import { CourseRankingView, RankingZone } from '../../../core/models/gamification.models';

@Component({
  selector: 'app-ranking-table',
  standalone: true,
  imports: [TranslatePipe, LucideAngularModule],
  templateUrl: './ranking-table.component.html'
})
export class RankingTableComponent {
  readonly ranking = input.required<CourseRankingView>();

  readonly TrophyIcon = Trophy;
  readonly AwardIcon = Award;
  readonly LockIcon = Lock;
  readonly InfoIcon = Info;
  readonly CheckIcon = CheckCircle2;

  zoneBadgeClasses(zone: RankingZone): string {
    switch (zone) {
      case 'P90':
        return 'border-rank-p90/40 bg-rank-p90/15 text-rank-p90';
      case 'P10':
        return 'border-rank-p10/40 bg-rank-p10/15 text-rank-p10';
      default:
        return 'border-rank-neutral/40 bg-rank-neutral/15 text-rank-neutral';
    }
  }
}
