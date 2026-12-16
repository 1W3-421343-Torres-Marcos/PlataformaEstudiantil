import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { NotificationSseService } from './notification-sse.service';

class FakeEventSource {
  onopen: ((this: EventSource, ev: Event) => unknown) | null = null;
  onerror: ((this: EventSource, ev: Event) => unknown) | null = null;
  closed = false;
  readonly listeners = new Map<string, ((ev: Event) => void)[]>();

  constructor(public readonly url: string) {}

  addEventListener(type: string, listener: EventListenerOrEventListenerObject): void {
    const fn =
      typeof listener === 'function'
        ? (listener as (ev: Event) => void)
        : (ev: Event) => listener.handleEvent(ev);
    const list = this.listeners.get(type) ?? [];
    list.push(fn);
    this.listeners.set(type, list);
  }

  emit(type: string, data: unknown): void {
    const ev = new MessageEvent(type, { data: typeof data === 'string' ? data : JSON.stringify(data) });
    for (const fn of this.listeners.get(type) ?? []) {
      fn(ev);
    }
  }

  triggerError(): void {
    this.onerror?.call(this as unknown as EventSource, new Event('error'));
  }

  close(): void {
    this.closed = true;
  }
}

describe('NotificationSseService', () => {
  let service: NotificationSseService;
  let httpMock: HttpTestingController;
  let createdSources: FakeEventSource[];

  beforeEach(() => {
    jasmine.clock().install();
    createdSources = [];
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(NotificationSseService);
    httpMock = TestBed.inject(HttpTestingController);
    service.backoffBaseMs = 500;
    service.eventSourceFactory = (url: string) => {
      const fake = new FakeEventSource(url);
      createdSources.push(fake);
      return fake as unknown as EventSource;
    };
  });

  afterEach(() => {
    service.disconnect();
    httpMock.verify();
    jasmine.clock().uninstall();
  });

  it('cierra EventSource en onerror, espera backoff y pide nuevo ticket antes de reconectar', () => {
    service.connect();

    httpMock.expectOne('/api/v1/engagement/notifications?limit=30').flush({
      items: [],
      unreadCount: 0
    });

    const ticketReq1 = httpMock.expectOne('/api/v1/engagement/notifications/stream-ticket');
    expect(ticketReq1.request.method).toBe('POST');
    ticketReq1.flush({
      ticket: 'tkt-1',
      expiresInSeconds: 45,
      streamPath: '/api/v1/engagement/notifications/stream?ticket=tkt-1'
    });

    expect(createdSources.length).toBe(1);
    const firstSource = createdSources[0];
    expect(firstSource.url).toBe('/api/v1/engagement/notifications/stream?ticket=tkt-1');

    firstSource.emit('unread-count', { unreadCount: 2 });
    firstSource.emit('notification', {
      id: 'n-1',
      courseId: 'c-1',
      eventType: 'challenge.published',
      severity: 'INFO',
      title: 'Nuevo desafio',
      message: 'Publicado AVL',
      metadata: {},
      read: false,
      readAt: null,
      createdAt: '2026-12-16T12:00:00Z'
    });

    expect(service.connected()).toBeTrue();
    expect(service.unreadCount()).toBe(2);
    expect(service.notifications().length).toBe(1);

    // Simular caida de red / SSE onerror
    firstSource.triggerError();
    expect(firstSource.closed).toBeTrue();
    expect(service.connected()).toBeFalse();
    expect(service.reconnecting()).toBeTrue();

    // Antes del backoff no se debe solicitar ni abrir nuevo stream
    httpMock.expectNone('/api/v1/engagement/notifications/stream-ticket');
    expect(createdSources.length).toBe(1);

    // Avanzar backoff (500ms) -> debe solicitar un NUEVO ticket
    jasmine.clock().tick(500);
    const ticketReq2 = httpMock.expectOne('/api/v1/engagement/notifications/stream-ticket');
    expect(ticketReq2.request.method).toBe('POST');
    ticketReq2.flush({
      ticket: 'tkt-2',
      expiresInSeconds: 45,
      streamPath: '/api/v1/engagement/notifications/stream?ticket=tkt-2'
    });

    expect(createdSources.length).toBe(2);
    expect(createdSources[1].url).toBe('/api/v1/engagement/notifications/stream?ticket=tkt-2');

    createdSources[1].emit('unread-count', { unreadCount: 2 });
    expect(service.connected()).toBeTrue();
    expect(service.reconnecting()).toBeFalse();
  });
});
