import { DestroyRef, Injectable, inject, signal } from '@angular/core';

export const DESKTOP_MIN_WIDTH = 1024;

@Injectable({ providedIn: 'root' })
export class ViewportService {
  private readonly destroyRef = inject(DestroyRef);
  readonly isDesktop = signal<boolean>(this.evaluateIsDesktop());

  constructor() {
    if (typeof window !== 'undefined') {
      const onResize = (): void => {
        this.isDesktop.set(this.evaluateIsDesktop());
      };
      window.addEventListener('resize', onResize, { passive: true });
      this.destroyRef.onDestroy(() => window.removeEventListener('resize', onResize));
    }
  }

  evaluateIsDesktop(): boolean {
    if (typeof window === 'undefined') {
      return true;
    }
    return window.innerWidth >= DESKTOP_MIN_WIDTH;
  }
}
