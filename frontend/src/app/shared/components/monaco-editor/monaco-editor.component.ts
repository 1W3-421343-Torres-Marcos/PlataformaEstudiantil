import {
  AfterViewInit,
  Component,
  ElementRef,
  NgZone,
  OnDestroy,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild
} from '@angular/core';
import { TranslatePipe } from '@ngx-translate/core';

interface MonacoDisposable {
  dispose(): void;
}

interface MonacoCodeEditor {
  getValue(): string;
  setValue(value: string): void;
  updateOptions(options: { readOnly?: boolean }): void;
  onDidChangeModelContent(listener: () => void): MonacoDisposable;
  getModel(): unknown;
  dispose(): void;
}

interface MonacoGlobal {
  editor: {
    create(container: HTMLElement, options: Record<string, unknown>): MonacoCodeEditor;
    setModelLanguage(model: unknown, languageId: string): void;
  };
}

interface AmdRequire {
  (deps: string[], onLoad: () => void, onError?: (err: unknown) => void): void;
  config(config: { paths: Record<string, string> }): void;
}

declare global {
  interface Window {
    monaco?: MonacoGlobal;
    require?: AmdRequire;
  }
}

let monacoLoadPromise: Promise<MonacoGlobal | null> | null = null;

function loadMonacoAmd(): Promise<MonacoGlobal | null> {
  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return Promise.resolve(null);
  }
  if (window.monaco?.editor) {
    return Promise.resolve(window.monaco);
  }
  if (monacoLoadPromise) {
    return monacoLoadPromise;
  }

  monacoLoadPromise = new Promise<MonacoGlobal | null>((resolve) => {
    const startAmd = (): void => {
      if (!window.require) {
        resolve(null);
        return;
      }
      try {
        window.require.config({ paths: { vs: '/assets/monaco/vs' } });
        window.require(
          ['vs/editor/editor.main'],
          () => resolve(window.monaco ?? null),
          () => resolve(null)
        );
      } catch {
        resolve(null);
      }
    };

    if (window.require) {
      startAmd();
      return;
    }

    const script = document.createElement('script');
    script.src = '/assets/monaco/vs/loader.js';
    script.async = true;
    script.onload = startAmd;
    script.onerror = () => resolve(null);
    document.head.appendChild(script);
  });

  return monacoLoadPromise;
}

@Component({
  selector: 'app-monaco-editor',
  standalone: true,
  imports: [TranslatePipe],
  template: `
    <div class="relative h-full min-h-[360px] w-full overflow-hidden rounded-lg border border-border bg-app">
      @if (fallbackMode()) {
        <textarea
          class="h-full min-h-[360px] w-full resize-none bg-app p-4 font-mono text-sm text-ink-primary focus:outline-none"
          [value]="code()"
          [readOnly]="readOnly()"
          (input)="onFallbackInput($event)"
          [attr.aria-label]="'workspace.editorAria' | translate"
          spellcheck="false"
        ></textarea>
      } @else {
        <div
          #editorContainer
          class="h-full min-h-[360px] w-full"
          [attr.aria-label]="'workspace.editorAria' | translate"
        ></div>
      }
    </div>
  `
})
export class MonacoEditorComponent implements AfterViewInit, OnDestroy {
  private readonly ngZone = inject(NgZone);

  readonly code = input<string>('');
  readonly language = input<string>('python');
  readonly readOnly = input<boolean>(false);
  readonly codeChange = output<string>();

  readonly editorContainer = viewChild<ElementRef<HTMLElement>>('editorContainer');
  readonly fallbackMode = signal(false);

  private editorInstance: MonacoCodeEditor | null = null;
  private changeDisposable: MonacoDisposable | null = null;
  private destroyed = false;
  private internalUpdate = false;

  constructor() {
    effect(() => {
      const nextCode = this.code();
      if (this.editorInstance && !this.internalUpdate && this.editorInstance.getValue() !== nextCode) {
        this.internalUpdate = true;
        this.editorInstance.setValue(nextCode);
        this.internalUpdate = false;
      }
    });

    effect(() => {
      const nextLang = this.language();
      const model = this.editorInstance?.getModel();
      if (this.editorInstance && model && window.monaco?.editor) {
        window.monaco.editor.setModelLanguage(model, nextLang);
      }
    });

    effect(() => {
      const nextReadOnly = this.readOnly();
      if (this.editorInstance) {
        this.editorInstance.updateOptions({ readOnly: nextReadOnly });
      }
    });
  }

  async ngAfterViewInit(): Promise<void> {
    const container = this.editorContainer()?.nativeElement;
    if (!container) {
      this.fallbackMode.set(true);
      return;
    }

    const monaco = await loadMonacoAmd();
    if (this.destroyed) {
      return;
    }
    if (!monaco) {
      this.fallbackMode.set(true);
      return;
    }

    this.ngZone.runOutsideAngular(() => {
      this.editorInstance = monaco.editor.create(container, {
        value: this.code(),
        language: this.language(),
        theme: 'vs-dark',
        readOnly: this.readOnly(),
        automaticLayout: true,
        minimap: { enabled: false },
        fontFamily: 'JetBrains Mono, ui-monospace, monospace',
        fontSize: 14,
        scrollBeyondLastLine: false,
        tabSize: 4
      });

      this.changeDisposable = this.editorInstance.onDidChangeModelContent(() => {
        if (this.internalUpdate || !this.editorInstance) {
          return;
        }
        const value = this.editorInstance.getValue();
        this.ngZone.run(() => {
          this.internalUpdate = true;
          this.codeChange.emit(value);
          this.internalUpdate = false;
        });
      });
    });
  }

  onFallbackInput(event: Event): void {
    const target = event.target as HTMLTextAreaElement;
    this.codeChange.emit(target.value);
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    this.changeDisposable?.dispose();
    this.editorInstance?.dispose();
    this.changeDisposable = null;
    this.editorInstance = null;
  }
}
