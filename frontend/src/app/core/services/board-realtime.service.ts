import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { Client, IMessage, StompSubscription } from '@stomp/stompjs';

/** Aviso de cambio en un tablero (backend: BoardEvent). */
export interface BoardEvent {
  type: string;
  boardId: string;
  entityId: string | null;
  version: number | null;
  occurredAt: string;
  /** Usuario que hizo el cambio. */
  actor: string;
  payload: Record<string, unknown>;
}

/**
 * connecting: aún no hay conexión; live: recibiendo avisos; lost: se perdió y se está reintentando;
 * revoked: el servidor cerró la conexión porque quien mira dejó de ser miembro (4403), y no se reintenta.
 */
export type RealtimeStatus = 'connecting' | 'live' | 'lost' | 'revoked';

/** Código de cierre del servidor al retirar a alguien del tablero o al salir él (diseño 2b §5.2). */
export const ACCESS_REVOKED_CLOSE_CODE = 4403;

/**
 * Conexión STOMP con el tablero abierto (Rev18 §11 y §12.4).
 *
 * El navegador envía la cookie de sesión al abrir el WebSocket (misma origen), así que no hace falta token.
 * Al conectar, y en cada reconexión, avisa con `onSync` para que la pantalla recargue el tablero completo por REST:
 * no hay repetición de avisos perdidos.
 *
 * Se crea una instancia por pantalla (provider del componente), que se cierra al salir de ella.
 */
@Injectable()
export class BoardRealtimeService {
  private client: Client | null = null;
  private subscription: StompSubscription | null = null;
  private readonly _status = signal<RealtimeStatus>('connecting');
  readonly status = this._status.asReadonly();

  constructor() {
    inject(DestroyRef).onDestroy(() => this.disconnect());
  }

  /**
   * @param onEvent se llama con cada aviso recibido
   * @param onSync  se llama al reconectar y en cada reintento fallido: el estado local puede estar desfasado y hay que
   *                releer el tablero. Si la sesión del servidor ya no existe, esa lectura responde 401 y la pantalla
   *                vuelve al acceso; sin esto, la pantalla seguiría reintentando el WebSocket para siempre.
   * @param onRevoked se llama cuando el servidor cierra con 4403: quien mira dejó de ser miembro. No se reintenta; la
   *                pantalla relee el tablero y decide (404: ya no es miembro; 200: le han vuelto a añadir y reconecta).
   */
  connect(boardId: string, onEvent: (event: BoardEvent) => void, onSync: () => void, onRevoked: () => void = () => undefined): void {
    this.disconnect();
    let connectedBefore = false;
    const client = new Client({
      brokerURL: this.url(),
      reconnectDelay: 5000,
      heartbeatIncoming: 0,
      heartbeatOutgoing: 0,
      onConnect: () => {
        this.subscription = client.subscribe(`/topic/boards/${boardId}`, (message: IMessage) => {
          onEvent(JSON.parse(message.body) as BoardEvent);
        });
        this._status.set('live');
        // En la primera conexión la pantalla acaba de cargar el tablero; en las siguientes, se resincroniza.
        if (connectedBefore) onSync();
        connectedBefore = true;
      },
      onWebSocketClose: (event?: CloseEvent) => {
        this.subscription = null;
        if (event?.code === ACCESS_REVOKED_CLOSE_CODE) {
          // El cliente se desactiva aquí mismo, antes de que programe el reintento.
          if (this.client === client) this.disconnect();
          this._status.set('revoked');
          onRevoked();
          return;
        }
        if (!connectedBefore) return;
        // Cada cierre tras haber estado conectado (la caída y los reintentos fallidos) comprueba la sesión por REST.
        if (this._status() === 'lost') onSync();
        this._status.set('lost');
      },
      onStompError: () => this._status.set('lost')
    });
    this.client = client;
    client.activate();
  }

  disconnect(): void {
    this.subscription = null;
    const client = this.client;
    this.client = null;
    void client?.deactivate();
  }

  private url(): string {
    const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
    return `${protocol}//${location.host}/ws`;
  }
}
