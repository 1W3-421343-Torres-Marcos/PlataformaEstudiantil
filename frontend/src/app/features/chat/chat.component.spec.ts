import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { Subject } from 'rxjs';
import { ChatWsService } from '../../core/services/chat-ws.service';
import { AuthService } from '../../core/services/auth.service';
import { ChatComponent } from './chat.component';

describe('ChatComponent', () => {
  let httpMock: HttpTestingController;
  const mockWs = {
    state: signal('connected' as const),
    incomingMessage$: new Subject(),
    connect: jasmine.createSpy('connect'),
    disconnect: jasmine.createSpy('disconnect')
  };

  beforeEach(async () => {
    mockWs.connect.calls.reset();
    await TestBed.configureTestingModule({
      imports: [ChatComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTranslateService({ defaultLanguage: 'es' }),
        { provide: ChatWsService, useValue: mockWs },
        { provide: AuthService, useValue: { userRole: signal('ALUMNO') } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => 'c-1' } } } }
      ]
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('carga canales, envia mensaje sin input file y muestra apelacion ante bloqueo', () => {
    const fixture = TestBed.createComponent(ChatComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('input[type="file"]')).toBeNull();

    const chReq = httpMock.expectOne('/api/v1/engagement/courses/c-1/chat/channels');
    chReq.flush([
      {
        id: 'ch-1',
        courseId: 'c-1',
        channelType: 'GROUP_SOCIAL',
        collectionName: 'chat_social',
        title: 'Canal social',
        participantAId: null,
        participantBId: null,
        lastSequenceNumber: 0
      }
    ]);

    const msgListReq = httpMock.expectOne('/api/v1/engagement/chat/channels/ch-1/messages');
    msgListReq.flush([]);
    fixture.detectChanges();

    expect(mockWs.connect).toHaveBeenCalledWith('ch-1');

    const comp = fixture.componentInstance;
    comp.draft.set('Mensaje de prueba');
    comp.sendMessage();

    const sendReq = httpMock.expectOne('/api/v1/engagement/chat/channels/ch-1/messages');
    sendReq.flush({
      id: 'm-1',
      channelId: 'ch-1',
      courseId: 'c-1',
      collectionName: 'chat_social',
      sequenceNumber: 1,
      senderUserId: 'u-1',
      senderRole: 'ALUMNO',
      content: 'Mensaje de prueba',
      replyToMessageId: null,
      quoteText: null,
      deliveryStatus: 'BLOCKED_MODERATION',
      blockedByModeration: true,
      appealAllowed: true,
      moderationSeverity: 'MEDIUM',
      moderationCategories: ['CONVIVENCIA'],
      createdAt: '2026-12-23T12:00:00Z'
    });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="chat-appeal-btn"]')).not.toBeNull();
  });
});
