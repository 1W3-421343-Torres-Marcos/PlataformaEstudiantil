import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import {
  ArrowLeft,
  Code2,
  Lock,
  LucideAngularModule,
  Plus,
  Route,
  Sparkles,
  Trash2,
  Unlock
} from 'lucide-angular';
import {
  ChallengeCategory,
  ChallengeDifficulty,
  ChallengeView,
  CourseRoadmapView,
  RoadmapBestPracticeView
} from '../../core/models/academic.models';
import { AcademicService } from '../../core/services/academic.service';
import { AuthService } from '../../core/services/auth.service';
import { ParsedApiError, parseApiError } from '../../core/utils/api-error.util';
import { RoadmapCanvasComponent } from '../../shared/components/roadmap-canvas/roadmap-canvas.component';
import { StatusBadgeComponent } from '../../shared/components/status-badge/status-badge.component';

@Component({
  selector: 'app-roadmap',
  standalone: true,
  imports: [FormsModule, RouterLink, TranslatePipe, LucideAngularModule, StatusBadgeComponent, RoadmapCanvasComponent],
  templateUrl: './roadmap.component.html'
})
export class RoadmapComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly academicService = inject(AcademicService);
  private readonly authService = inject(AuthService);

  readonly BackIcon = ArrowLeft;
  readonly RouteIcon = Route;
  readonly LockIcon = Lock;
  readonly UnlockIcon = Unlock;
  readonly PlusIcon = Plus;
  readonly CodeIcon = Code2;
  readonly XpIcon = Sparkles;
  readonly TrashIcon = Trash2;

  readonly courseId = signal('');
  readonly roadmap = signal<CourseRoadmapView | null>(null);
  readonly challenges = signal<ChallengeView[]>([]);
  readonly bestPractices = signal<RoadmapBestPracticeView[]>([]);
  readonly viewMode = signal<'GRAPH' | 'LIST'>('GRAPH');
  readonly apiError = signal<ParsedApiError | null>(null);

  readonly isManager = computed(() => {
    const role = this.authService.userRole();
    return role === 'ADMIN' || role === 'PROFESOR';
  });

  readonly assignedChallengeIds = computed(() => {
    const ids = new Set<string>();
    for (const sec of this.roadmap()?.sections ?? []) {
      for (const node of sec.nodes) {
        if (node.challengeId) {
          ids.add(node.challengeId);
        }
      }
    }
    return ids;
  });

  readonly availableChallengesForNode = computed(() => {
    const assigned = this.assignedChallengeIds();
    return this.challenges().filter((ch) => !assigned.has(ch.id));
  });

  readonly newSectionTitle = signal('');
  readonly newSectionDesc = signal('');
  readonly newSectionOrder = signal(0);
  readonly newSectionThreshold = signal<number | null>(null);

  readonly targetSectionId = signal('');
  readonly nodeTitle = signal('');
  readonly nodeChallengeId = signal('');
  readonly nodeOrder = signal(0);
  readonly nodeMandatory = signal(true);
  readonly nodeNotificationMessage = signal('');

  readonly challengeTitle = signal('');
  readonly challengeStatement = signal('');
  readonly challengeCategory = signal<ChallengeCategory>('PRACTICAL');
  readonly challengeSubtype = signal('ALGORITHMS');
  readonly challengeDifficulty = signal<ChallengeDifficulty>('BASICO');
  readonly challengeMandatory = signal(true);
  readonly challengeMaxRetries = signal(3);
  readonly challengeLanguageId = signal(71);
  readonly challengeStarterCode = signal('print(input())');
  readonly challengeStdin = signal('42');
  readonly challengeExpectedStdout = signal('42');
  readonly challengeOptionsText = signal('A\nB\nC');
  readonly challengeCorrectOption = signal('A');
  readonly challengeLifeRecoveryPool = signal(false);

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('courseId') ?? '';
    this.courseId.set(id);
    if (id) {
      this.loadRoadmap();
      if (this.isManager()) {
        this.loadChallenges();
      }
    }
  }

  loadRoadmap(): void {
    this.apiError.set(null);
    this.academicService.getRoadmap(this.courseId()).subscribe({
      next: (view) => {
        this.roadmap.set(view);
        this.newSectionOrder.set(view.sections.length);
        if (!this.targetSectionId() && view.sections.length > 0) {
          this.targetSectionId.set(view.sections[0].id);
        }
        if (this.isManager()) {
          this.academicService.getRoadmapBestPractices(this.courseId()).subscribe({
            next: (tips) => this.bestPractices.set(tips),
            error: () => this.bestPractices.set([])
          });
        }
        const selectedSec = view.sections.find((s) => s.id === this.targetSectionId());
        if (selectedSec) {
          this.nodeOrder.set(selectedSec.nodes.length);
        }
        if (this.nodeChallengeId() && this.assignedChallengeIds().has(this.nodeChallengeId())) {
          const nextAvailable = this.availableChallengesForNode()[0];
          this.nodeChallengeId.set(nextAvailable ? nextAvailable.id : '');
        }
        this.authService.setActiveCourse({
          id: view.courseId,
          title: view.title,
          status: view.courseStatus
        });
      },
      error: (err: unknown) => this.apiError.set(parseApiError(err, 'roadmap.errors.loadFailed'))
    });
  }

  loadChallenges(): void {
    this.academicService.listChallenges().subscribe({
      next: (list) => {
        this.challenges.set(list);
        const available = this.availableChallengesForNode();
        if ((!this.nodeChallengeId() || this.assignedChallengeIds().has(this.nodeChallengeId())) && available.length > 0) {
          this.nodeChallengeId.set(available[0].id);
        }
      }
    });
  }

  addSection(): void {
    if (this.roadmap()?.readOnly) {
      return;
    }
    this.apiError.set(null);
    this.academicService
      .addRoadmapSection(this.courseId(), {
        title: this.newSectionTitle().trim(),
        description: this.newSectionDesc().trim() || undefined,
        orderIndex: Number(this.newSectionOrder()),
        unlockXpThreshold: this.newSectionThreshold()
      })
      .subscribe({
        next: () => {
          this.newSectionTitle.set('');
          this.newSectionDesc.set('');
          this.loadRoadmap();
        },
        error: (err: unknown) =>
          this.apiError.set(parseApiError(err, 'roadmap.errors.addSectionFailed'))
      });
  }

  onTargetSectionChange(sectionId: string): void {
    this.targetSectionId.set(sectionId);
    const sec = this.roadmap()?.sections.find((s) => s.id === sectionId);
    if (sec) {
      this.nodeOrder.set(sec.nodes.length);
    }
  }

  addNode(): void {
    if (this.roadmap()?.readOnly || !this.targetSectionId()) {
      return;
    }
    this.apiError.set(null);
    this.academicService
      .addRoadmapNode(this.courseId(), this.targetSectionId(), {
        challengeId: this.nodeChallengeId() || null,
        title: this.nodeTitle().trim(),
        orderIndex: Number(this.nodeOrder()),
        mandatory: this.nodeMandatory(),
        notificationMessage: this.nodeNotificationMessage().trim() || null
      })
      .subscribe({
        next: () => {
          this.nodeTitle.set('');
          this.nodeChallengeId.set('');
          this.nodeNotificationMessage.set('');
          this.loadRoadmap();
        },
        error: (err: unknown) =>
          this.apiError.set(parseApiError(err, 'roadmap.errors.addNodeFailed'))
      });
  }

  removeNode(sectionId: string, nodeId: string): void {
    if (this.roadmap()?.readOnly) {
      return;
    }
    this.apiError.set(null);
    this.academicService.deactivateRoadmapNode(this.courseId(), sectionId, nodeId).subscribe({
      next: () => this.loadRoadmap(),
      error: (err: unknown) =>
        this.apiError.set(parseApiError(err, 'roadmap.errors.removeNodeFailed'))
    });
  }

  onChallengeCategoryChange(category: ChallengeCategory): void {
    this.challengeCategory.set(category);
    this.challengeSubtype.set(category === 'PRACTICAL' ? 'ALGORITHMS' : 'MULTIPLE_CHOICE');
  }

  createChallenge(): void {
    if (this.roadmap()?.readOnly) {
      return;
    }
    this.apiError.set(null);
    const isPractical = this.challengeCategory() === 'PRACTICAL';
    const options = this.challengeOptionsText()
      .split('\n')
      .map((line) => line.trim())
      .filter((line) => line.length > 0);
    const matchedIdx = options.indexOf(this.challengeCorrectOption().trim());
    const correctIndex = matchedIdx >= 0 ? matchedIdx : 0;

    this.academicService
      .createChallenge({
        title: this.challengeTitle().trim(),
        statementMd: this.challengeStatement().trim(),
        category: this.challengeCategory(),
        subtype: this.challengeSubtype(),
        difficulty: this.challengeDifficulty(),
        mandatory: this.challengeMandatory(),
        maxRetries: Number(this.challengeMaxRetries()),
        languageId: isPractical ? Number(this.challengeLanguageId()) : null,
        starterCode: isPractical ? this.challengeStarterCode() : null,
        theoreticalConfig: isPractical
          ? null
          : {
              options,
              correctIndex
            },
        testCases: isPractical
          ? [
              {
                stdin: this.challengeStdin(),
                expectedOutput: this.challengeExpectedStdout(),
                visible: true
              }
            ]
          : null,
        lifeRecoveryPool: this.challengeLifeRecoveryPool()
      })
      .subscribe({
        next: (created) => {
          this.challenges.update((list) => [created, ...list]);
          this.nodeChallengeId.set(created.id);
          if (!this.nodeTitle().trim()) {
            this.nodeTitle.set(created.title);
          }
          this.challengeTitle.set('');
          this.challengeStatement.set('');
          this.challengeLifeRecoveryPool.set(false);
        },
        error: (err: unknown) =>
          this.apiError.set(parseApiError(err, 'roadmap.errors.createChallengeFailed'))
      });
  }
}
