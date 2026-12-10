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

  it('parsea JSON_OBJECT (PAR-13) y PERCENT (PAR-04) antes de enviar PUT', () => {
    const fixture = TestBed.createComponent(ParametersAdminComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    const listReq = httpMock.expectOne('/api/v1/iam/parameters');
    listReq.flush([
      {
        code: 'PAR-04',
        name: 'Variacion calidad y tiempo',
        description: 'Porcentaje',
        valueType: 'PERCENT',
        value: 15,
        defaultValue: 15,
        version: 1,
        updatedBy: null,
        updatedAt: '2026-12-09T12:00:00Z'
      },
      {
        code: 'PAR-13',
        name: 'Maximo reintentos desafio',
        description: 'Objeto max/default',
        valueType: 'JSON_OBJECT',
        value: { max: 3, default: 0 },
        defaultValue: { max: 3, default: 0 },
        version: 1,
        updatedBy: null,
        updatedAt: '2026-12-09T12:00:00Z'
      }
    ]);

    component.updateDraft('PAR-13', '{"max":4,"default":1}');
    component.saveParameter(component.parameters()[1]);

    const putPar13 = httpMock.expectOne('/api/v1/iam/admin/parameters/PAR-13');
    expect(putPar13.request.body).toEqual({ value: { max: 4, default: 1 } });
    putPar13.flush({
      code: 'PAR-13',
      name: 'Maximo reintentos desafio',
      description: 'Objeto max/default',
      valueType: 'JSON_OBJECT',
      value: { max: 4, default: 1 },
      defaultValue: { max: 3, default: 0 },
      version: 2,
      updatedBy: 'u-admin',
      updatedAt: '2026-12-10T08:15:00Z'
    });

    component.updateDraft('PAR-04', '20');
    component.saveParameter(component.parameters()[0]);

    const putPar04 = httpMock.expectOne('/api/v1/iam/admin/parameters/PAR-04');
    expect(putPar04.request.body).toEqual({ value: 20 });
    putPar04.flush({
      code: 'PAR-04',
      name: 'Variacion calidad y tiempo',
      description: 'Porcentaje',
      valueType: 'PERCENT',
      value: 20,
      defaultValue: 15,
      version: 2,
      updatedBy: 'u-admin',
      updatedAt: '2026-12-10T08:15:00Z'
    });
  });

  it('consulta historial de un parámetro y puebla el modal', () => {
    const fixture = TestBed.createComponent(ParametersAdminComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    const listReq = httpMock.expectOne('/api/v1/iam/parameters');
    listReq.flush([]);

    component.loadHistory('PAR-08');
    expect(component.selectedHistoryCode()).toBe('PAR-08');
    expect(component.loadingHistory()).toBeTrue();

    const histReq = httpMock.expectOne('/api/v1/iam/admin/parameters/PAR-08/history');
    expect(histReq.request.method).toBe('GET');
    histReq.flush([
      {
        id: 'h-1',
        parameterCode: 'PAR-08',
        previousValue: 500,
        newValue: 250,
        effectiveFrom: '2026-12-10T08:15:00Z',
        updatedBy: 'u-admin',
        version: 2
      }
    ]);

    expect(component.loadingHistory()).toBeFalse();
    expect(component.historyEntries().length).toBe(1);
    expect(component.historyEntries()[0].version).toBe(2);
  });
});
