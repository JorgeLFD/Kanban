import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

// Cliente STOMP falso: guarda la configuracion para poder simular conexiones y avisos.
// vi.hoisted lo declara antes de que vi.mock (que Vitest sube al principio del archivo) lo use.
interface FakeConfig { brokerURL: string; onConnect: () => void; onWebSocketClose: () => void }
const fake = vi.hoisted(() => {
  const created: Array<{
    config: FakeConfig;
    destination: string;
    deliver: (m: { body: string }) => void;
  }> = [];
  class FakeClient {
    destination = '';
    deliver: (m: { body: string }) => void = () => undefined;
    activate = () => undefined;
    deactivate = () => Promise.resolve();
    constructor(public config: FakeConfig) { created.push(this); }
    subscribe(destination: string, callback: (m: { body: string }) => void) {
      this.destination = destination;
      this.deliver = callback;
      return { unsubscribe: () => undefined };
    }
  }
  return { created, FakeClient };
});
vi.mock('@stomp/stompjs', () => ({ Client: fake.FakeClient }));
const created = fake.created;

import { BoardRealtimeService } from './board-realtime.service';

describe('BoardRealtimeService', () => {
  let service: BoardRealtimeService;

  beforeEach(() => {
    created.length = 0;
    TestBed.configureTestingModule({ providers: [BoardRealtimeService] });
    service = TestBed.inject(BoardRealtimeService);
  });

  it('se suscribe al tablero y entrega los avisos', () => {
    const onEvent = vi.fn();
    service.connect('b1', onEvent, vi.fn());
    const client = created[0];
    expect(client.config.brokerURL).toMatch(/^ws:\/\/.+\/ws$/);
    client.config.onConnect();
    expect(client.destination).toBe('/topic/boards/b1');
    expect(service.status()).toBe('live');
    client.deliver({ body: JSON.stringify({ type: 'TASK_CREATED', actor: 'otro' }) });
    expect(onEvent).toHaveBeenCalledWith({ type: 'TASK_CREATED', actor: 'otro' });
  });

  it('avisa de la perdida de conexion y pide resincronizar solo al reconectar', () => {
    const onSync = vi.fn();
    service.connect('b1', vi.fn(), onSync);
    const client = created[0];
    client.config.onConnect();
    expect(onSync).not.toHaveBeenCalled();
    client.config.onWebSocketClose();
    expect(service.status()).toBe('lost');
    client.config.onConnect();
    expect(onSync).toHaveBeenCalledTimes(1);
    expect(service.status()).toBe('live');
  });
});
