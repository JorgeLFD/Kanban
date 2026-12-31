import { DestroyRef, Signal, inject, signal } from '@angular/core';

/** Cada cuánto avanza el reloj de la pantalla (diseño del Hito 3, §9.3). */
export const NOW_TICK_MS = 30_000;

/**
 * Hora actual (en milisegundos) que avanza sola cada 30 s, para que «Vencida» aparezca cuando pasa el momento sin
 * recargar la página. Se llama al crear el componente y se para al destruirlo.
 */
export function injectNow(): Signal<number> {
  const now = signal(Date.now());
  const timer = setInterval(() => now.set(Date.now()), NOW_TICK_MS);
  inject(DestroyRef).onDestroy(() => clearInterval(timer));
  return now.asReadonly();
}
