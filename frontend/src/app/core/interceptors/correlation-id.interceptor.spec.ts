import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CORRELATION_ID_HEADER, correlationIdInterceptor } from './correlation-id.interceptor';

describe('correlationIdInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([correlationIdInterceptor])),
        provideHttpClientTesting()
      ]
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('agrega X-Correlation-Id a llamadas /actuator y /api', () => {
    http.get('/actuator/health').subscribe();
    const reqActuator = httpMock.expectOne('/actuator/health');
    const cid = reqActuator.request.headers.get(CORRELATION_ID_HEADER);
    expect(cid).toBeTruthy();
    reqActuator.flush({ status: 'UP' });

    http.get('/api/v1/gateway/health').subscribe();
    const reqApi = httpMock.expectOne('/api/v1/gateway/health');
    expect(reqApi.request.headers.get(CORRELATION_ID_HEADER)).toBeTruthy();
    reqApi.flush({ status: 'UP' });
  });

  it('no modifica peticiones estáticas de /assets/i18n', () => {
    http.get('/assets/i18n/es.json').subscribe();
    const reqAssets = httpMock.expectOne('/assets/i18n/es.json');
    expect(reqAssets.request.headers.has(CORRELATION_ID_HEADER)).toBeFalse();
    reqAssets.flush({});
  });
});
