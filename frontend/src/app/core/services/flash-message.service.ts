import { Injectable, signal } from '@angular/core';

/**
 * Aviso que una pantalla deja para la siguiente, por ejemplo al volver a la lista de tableros porque quien miraba
 * dejó de ser miembro. La pantalla que lo muestra lo recoge una sola vez con {@link take}.
 */
@Injectable({ providedIn: 'root' })
export class FlashMessageService {
  private readonly message = signal<string | null>(null);

  set(message: string): void {
    this.message.set(message);
  }

  /** Devuelve el aviso pendiente y lo borra. */
  take(): string | null {
    const message = this.message();
    this.message.set(null);
    return message;
  }
}
