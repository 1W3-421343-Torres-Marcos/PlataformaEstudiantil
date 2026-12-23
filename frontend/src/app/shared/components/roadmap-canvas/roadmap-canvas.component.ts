import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  FCreateConnectionEvent,
  FFlowModule,
  FMoveNodesEvent
} from '@foblex/flow';
import { TranslatePipe } from '@ngx-translate/core';
import {
  AlertTriangle,
  Link2,
  Lock,
  LucideAngularModule,
  Save,
  Trash2,
  Unlock
} from 'lucide-angular';
import {
  ChallengeView,
  CourseRoadmapView,
  RoadmapBestPracticeView,
  RoadmapSectionView,
  UnlockRuleType
} from '../../../core/models/academic.models';
import { AcademicService } from '../../../core/services/academic.service';
import { ParsedApiError, parseApiError } from '../../../core/utils/api-error.util';

@Component({
  selector: 'app-roadmap-canvas',
  standalone: true,
  imports: [FormsModule, FFlowModule, TranslatePipe, LucideAngularModule],
  templateUrl: './roadmap-canvas.component.html'
})
export class RoadmapCanvasComponent {
  private readonly academicService = inject(AcademicService);

  readonly roadmap = input.required<CourseRoadmapView>();
  readonly challenges = input<ChallengeView[]>([]);
  readonly editable = input(false);
  readonly bestPractices = input<RoadmapBestPracticeView[]>([]);

  readonly roadmapUpdated = output<CourseRoadmapView>();

  readonly LockIcon = Lock;
  readonly UnlockIcon = Unlock;
  readonly SaveIcon = Save;
  readonly LinkIcon = Link2;
  readonly TrashIcon = Trash2;
  readonly WarnIcon = AlertTriangle;

  readonly positions = signal<Record<string, { x: number; y: number }>>({});
  readonly edges = signal<{ sourceSectionId: string; targetSectionId: string }[]>([]);
  readonly selectedSectionId = signal<string | null>(null);
  readonly saving = signal(false);
  readonly apiError = signal<ParsedApiError | null>(null);
  readonly savedBanner = signal(false);

  readonly editTitle = signal('');
  readonly editDesc = signal('');
  readonly editXp = signal(0);
  readonly editRuleType = signal<UnlockRuleType>('XP_THRESHOLD');
  readonly editBadgeCode = signal('');
  readonly editChallengeId = signal('');
  readonly editUnlockDate = signal('');

  readonly selectedSection = computed<RoadmapSectionView | null>(() => {
    const id = this.selectedSectionId();
    if (!id) {
      return null;
    }
    return this.roadmap().sections.find((s) => s.id === id) ?? null;
  });

  readonly ruleTypes: UnlockRuleType[] = [
    'XP_THRESHOLD',
    'BADGE',
    'CHALLENGE',
    'DATE',
    'COMPOSITE_ALL'
  ];

  constructor() {
    effect(() => {
      const rm = this.roadmap();
      const pos: Record<string, { x: number; y: number }> = {};
      rm.sections.forEach((sec, idx) => {
        pos[sec.id] = {
          x: sec.posX ?? idx * 290 + 32,
          y: sec.posY ?? 80
        };
      });
      this.positions.set(pos);
      this.edges.set(
        (rm.edges ?? []).map((e) => ({
          sourceSectionId: e.sourceSectionId,
          targetSectionId: e.targetSectionId
        }))
      );
    });
  }

  getNodePosition(sec: RoadmapSectionView): { x: number; y: number } {
    return this.positions()[sec.id] ?? { x: sec.orderIndex * 290 + 32, y: 80 };
  }

  selectSection(sec: RoadmapSectionView): void {
    this.selectedSectionId.set(sec.id);
    this.editTitle.set(sec.title);
    this.editDesc.set(sec.description ?? '');
    this.editXp.set(sec.unlockXpThreshold);
    this.editRuleType.set(sec.unlockRuleType ?? 'XP_THRESHOLD');
    this.editBadgeCode.set(sec.unlockBadgeCode ?? '');
    this.editChallengeId.set(sec.unlockChallengeId ?? '');
    this.editUnlockDate.set(sec.unlockDate ? sec.unlockDate.slice(0, 16) : '');
    this.savedBanner.set(false);
    this.apiError.set(null);
  }

  onMoveNodes(event: FMoveNodesEvent): void {
    if (!this.editable()) {
      return;
    }
    const next = { ...this.positions() };
    for (const item of event.fNodes) {
      next[item.id] = { x: item.position.x, y: item.position.y };
    }
    this.positions.set(next);
  }

  onCreateConnection(event: FCreateConnectionEvent): void {
    if (!this.editable() || !event.fInputId) {
      return;
    }
    const sourceId = event.fOutputId.replace(/^out-/, '');
    const targetId = event.fInputId.replace(/^in-/, '');
    if (sourceId === targetId) {
      return;
    }
    const current = this.edges();
    if (current.some((e) => e.sourceSectionId === sourceId && e.targetSectionId === targetId)) {
      return;
    }
    this.edges.set([...current, { sourceSectionId: sourceId, targetSectionId: targetId }]);
  }

  removeEdge(index: number): void {
    if (!this.editable()) {
      return;
    }
    this.edges.set(this.edges().filter((_, i) => i !== index));
  }

  saveLayout(): void {
    if (!this.editable()) {
      return;
    }
    this.saving.set(true);
    this.apiError.set(null);
    this.savedBanner.set(false);
    const pos = this.positions();
    const sectionPositions = this.roadmap().sections.map((s) => ({
      sectionId: s.id,
      posX: Math.round(pos[s.id]?.x ?? 0),
      posY: Math.round(pos[s.id]?.y ?? 80)
    }));
    this.academicService
      .updateRoadmapLayout(this.roadmap().courseId, {
        sectionPositions,
        edges: this.edges()
      })
      .subscribe({
        next: (updated) => {
          this.saving.set(false);
          this.savedBanner.set(true);
          this.roadmapUpdated.emit(updated);
        },
        error: (err) => {
          this.saving.set(false);
          this.apiError.set(parseApiError(err));
        }
      });
  }

  saveSelectedRule(): void {
    const sec = this.selectedSection();
    if (!sec || !this.editable()) {
      return;
    }
    this.saving.set(true);
    this.apiError.set(null);
    this.savedBanner.set(false);
    const isoDate = this.editUnlockDate() ? new Date(this.editUnlockDate()).toISOString() : null;
    this.academicService
      .updateRoadmapSection(this.roadmap().courseId, sec.id, {
        title: this.editTitle().trim() || sec.title,
        description: this.editDesc().trim(),
        unlockXpThreshold: Math.max(0, this.editXp()),
        unlockRuleType: this.editRuleType(),
        unlockBadgeCode: this.editBadgeCode().trim() || null,
        unlockChallengeId: this.editChallengeId().trim() || null,
        unlockDate: isoDate,
        unlockRules:
          this.editRuleType() === 'COMPOSITE_ALL'
            ? [
                { type: 'XP_THRESHOLD', value: Math.max(0, this.editXp()) },
                ...(this.editBadgeCode().trim()
                  ? [{ type: 'BADGE', badgeCode: this.editBadgeCode().trim().toUpperCase() }]
                  : []),
                ...(this.editChallengeId().trim()
                  ? [{ type: 'CHALLENGE', challengeId: this.editChallengeId().trim() }]
                  : []),
                ...(isoDate ? [{ type: 'DATE', unlockDate: isoDate }] : [])
              ]
            : []
      })
      .subscribe({
        next: () => {
          this.saving.set(false);
          this.savedBanner.set(true);
          this.academicService.getRoadmap(this.roadmap().courseId).subscribe((rm) => {
            this.roadmapUpdated.emit(rm);
          });
        },
        error: (err) => {
          this.saving.set(false);
          this.apiError.set(parseApiError(err));
        }
      });
  }

  sectionTitleById(id: string): string {
    return this.roadmap().sections.find((s) => s.id === id)?.title ?? id.slice(0, 8);
  }
}
