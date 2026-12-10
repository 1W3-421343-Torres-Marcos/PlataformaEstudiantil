import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideTranslateService } from '@ngx-translate/core';
import { ParametersAdminComponent } from './parameters-admin.component';

describe('ParametersAdminComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ParametersAdminComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTranslateService({ defaultLanguage: 'es' })
      ]
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('lista parámetros PAR-* y guarda actualización de PAR-08', () => {
    const fixture = TestBed.createComponent(ParametersAdminComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    const listReq = httpMock.expectOne('/api/v1/iam/parameters');
    listReq.flush([
      {
        code: 'PAR-08',
        name: 'Umbral XP siguiente sección',
        description: 'XP necesario por defecto',
        valueType: 'INTEGER',
        value: 100,
        defaultValue: 100,
        version: 1,
        updatedBy: null,
        updatedAt: '2026-12-09T12:00:00Z'
      }
    ]);

    expect(component.parameters().length).toBe(1);
    component.updateDraft('PAR-08', '150');
    component.saveParameter(component.parameters()[0]);

    const putReq = httpMock.expectOne('/api/v1/iam/admin/parameters/PAR-08');
    expect(putReq.request.method).toBe('PUT');
    expect(putReq.request.body).toEqual({ value: 150 });
    putReq.flush({
      code: 'PAR-08',
      name: 'Umbral XP siguiente sección',
      description: 'XP necesario por defecto',
      valueType: 'INTEGER',
      value: 150,
      defaultValue: 100,
      version: 2,
      updatedBy: 'u-admin',
      updatedAt: '2026-12-09T12:10:00Z'
    });

    expect(component.parameters()[0].value).toBe(150);
    expect(component.parameters()[0].version).toBe(2);
    expect(component.savedCode()).toBe('PAR-08');
  });
});
