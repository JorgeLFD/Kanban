import { Injectable, signal } from '@angular/core';

export type ToastKind = 'success' | 'warning' | 'error';

export interface Toast {
  readonly id: number;
  readonly kind: ToastKind;
  readonly message: string;
}

/** Cuánto se ve cada aviso: el de éxito 5 s, el de advertencia 10 s y el de error hasta que se cierra. */
export const TOAST_DURATION: Record<ToastKind, number | null> = { success: 5_000, warning: 10_000, error: null };

/** Más avisos a la vez taparían el tablero: al llegar otro, se va el más antiguo. */
export const MAX_TOASTS = 4;

/**
 * Avisos flotantes de toda la aplicación (abajo a la derecha, encima de todo). Sustituyen a las bandas de las pantallas,
 * que empujaban el contenido hacia abajo. Viven en la raíz, así que un aviso sobrevive al cambiar de pantalla (por
 * ejemplo «Ya no eres miembro de este tablero» al volver a la lista). Con el ratón o el foco encima, el tiempo se para.
 */
@Injectable({ providedIn: 'root' })
export class ToastService {
  private readonly items = signal<Toast[]>([]);
  private readonly timers = new Map<number, ReturnType<typeof setTimeout>>();
  private nextId = 1;

  readonly toasts = this.items.asReadonly();

  success(message: string): void {
    this.show('success', message);
  }

  warning(message: string): void {
    this.show('warning', message);
  }

  error(message: string): void {
    this.show('error', message);
  }

  dismiss(id: number): void {
    this.stop(id);
    this.items.update(list => list.filter(t => t.id !== id));
  }

  /** Con el ratón o el foco encima no se va: así da tiempo a leerlo. */
  pause(id: number): void {
    this.stop(id);
  }

  /** Al salir, vuelve a contar el tiempo entero. */
  resume(id: number): void {
    const toast = this.items().find(t => t.id === id);
    if (toast) this.schedule(toast);
  }

  private show(kind: ToastKind, message: string): void {
    // El mismo aviso otra vez no se apila: se queda uno y vuelve a contar.
    const same = this.items().find(t => t.kind === kind && t.message === message);
    if (same) {
      this.schedule(same);
      return;
    }
    const toast: Toast = { id: this.nextId++, kind, message };
    const list = [...this.items(), toast];
    for (const old of list.splice(0, Math.max(0, list.length - MAX_TOASTS))) this.stop(old.id);
    this.items.set(list);
    this.schedule(toast);
  }

  private schedule(toast: Toast): void {
    this.stop(toast.id);
    const duration = TOAST_DURATION[toast.kind];
    if (duration !== null) this.timers.set(toast.id, setTimeout(() => this.dismiss(toast.id), duration));
  }

  private stop(id: number): void {
    clearTimeout(this.timers.get(id));
    this.timers.delete(id);
  }
}
