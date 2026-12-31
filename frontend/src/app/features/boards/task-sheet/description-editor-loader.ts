import { InjectionToken } from '@angular/core';
import type { createDescriptionEditor } from './description-editor';

/**
 * Carga el editor de la descripción. Por defecto lo descarga en un trozo aparte ({@code import()}, diseño del Hito 3,
 * §8.2), así que abrir el tablero o la ficha no lo descarga. Las pruebas lo pueden sustituir.
 */
export const DESCRIPTION_EDITOR_LOADER = new InjectionToken<() => Promise<typeof createDescriptionEditor>>(
  'DESCRIPTION_EDITOR_LOADER',
  { providedIn: 'root', factory: () => () => import('./description-editor').then(m => m.createDescriptionEditor) }
);
