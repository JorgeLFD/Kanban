import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

// Cliente STOMP falso: guarda la configuracion para poder simular conexiones y avisos.
// vi.hoisted lo declara antes de que vi.mock (que Vitest sube al principio del archivo) lo use.
interface FakeConfig { brokerURL: string; onConnect: () => void; onWebSocketClose: (event?: { code: number }) => void }
const fake = vi.hoisted(() => {
  const created: Array<{
    config: FakeConfig;
    deactivated: number;
    destination: string;
    deliver: (m: { body: string }) => void;
  }> = [];
  class FakeClient {
    destination = '';
    deliver: (m: { body: string }) => void = () => undefined;
    activate = () => undefined;
    deactivated = 0;
    deactivate = () => { this.deactivated++; return Promise.resolve(); };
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

  it('un cierre 4403 (ya no es miembro) no reintenta: se desactiva y avisa a la pantalla', () => {
    const onSync = vi.fn();
    const onRevoked = vi.fn();
    service.connect('b1', vi.fn(), onSync, onRevoked);
    const client = created[0];
    client.config.onConnect();
    client.config.onWebSocketClose({ code: 4403 });
    expect(client.deactivated).toBe(1);
    expect(service.status()).toBe('revoked');
    expect(onRevoked).toHaveBeenCalledTimes(1);
    expect(onSync).not.toHaveBeenCalled();
  });

  it('cualquier otro cierre sigue reintentando', () => {
    const onRevoked = vi.fn();
    service.connect('b1', vi.fn(), vi.fn(), onRevoked);
    const client = created[0];
    client.config.onConnect();
    client.config.onWebSocketClose({ code: 1006 });
    expect(client.deactivated).toBe(0);
    expect(service.status()).toBe('lost');
    expect(onRevoked).not.toHaveBeenCalled();
  });
});
