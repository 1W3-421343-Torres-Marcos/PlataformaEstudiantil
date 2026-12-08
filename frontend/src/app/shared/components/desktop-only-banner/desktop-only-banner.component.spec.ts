import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TranslateService, provideTranslateService } from '@ngx-translate/core';
import { DesktopOnlyBannerComponent } from './desktop-only-banner.component';

describe('DesktopOnlyBannerComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DesktopOnlyBannerComponent],
      providers: [provideRouter([]), provideTranslateService({ defaultLanguage: 'es' })]
    }).compileComponents();

    const translate = TestBed.inject(TranslateService);
    translate.setTranslation('es', {
      desktopOnly: {
        title: 'Sección exclusiva de escritorio',
        message: 'Esta sección requiere una computadora',
        detail: 'Detalle de requisito de escritorio.',
        backToDashboard: 'Volver al inicio'
      }
    });
    translate.use('es');
  });

  it('renderiza explícitamente el mensaje i18n de computadora requerida', () => {
    const fixture = TestBed.createComponent(DesktopOnlyBannerComponent);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Esta sección requiere una computadora');
  });
});
