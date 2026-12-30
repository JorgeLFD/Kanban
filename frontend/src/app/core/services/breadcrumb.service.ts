import { DestroyRef, Injectable, inject, signal } from '@angular/core';

/** Un tramo de la ruta de navegación de la barra superior. Sin {@code link}, es la página actual. */
export interface Crumb {
  label: string;
  link?: unknown[];
}

/**
 * Ruta de navegación de la barra superior (rediseño visual §3): «Tableros › …». Cada pantalla pone sus tramos al
 * cargarse y los quita al salir; «Tableros» va siempre delante y no se guarda aquí.
 */
@Injectable({ providedIn: 'root' })
export class BreadcrumbService {
  private readonly _crumbs = signal<Crumb[]>([]);
  readonly crumbs = this._crumbs.asReadonly();

  set(crumbs: Crumb[]): void {
    this._crumbs.set(crumbs);
  }

  clear(): void {
    this._crumbs.set([]);
  }
}

/**
 * Para usar en el constructor (o al declarar un campo) de una pantalla: devuelve con qué poner sus tramos y los quita
 * al salir de ella.
 */
export function screenBreadcrumb(): (crumbs: Crumb[]) => void {
  const service = inject(BreadcrumbService);
  inject(DestroyRef).onDestroy(() => service.clear());
  return crumbs => service.set(crumbs);
}
