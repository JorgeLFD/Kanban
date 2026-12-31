import { TaskResponse } from '../../core/services/board-api.service';

/**
 * Buscador del tablero (PO, 31/12/2026): en lugar de una lista aparte, marca en el tablero las tarjetas que coinciden.
 * Busca lo mismo que el servidor (especificación 2a §8.1): el texto dentro del código o del título, sin distinguir
 * mayúsculas. Además no distingue acentos, para que «diseno» encuentre «Diseño». Lo hace la pantalla con las tareas
 * que ya tiene: es instantáneo y sigue al tablero cuando cambia en tiempo real.
 */
export function normalizeForSearch(text: string): string {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLocaleLowerCase('es');
}

export function matchesSearch(task: Pick<TaskResponse, 'code' | 'title'>, query: string): boolean {
  const q = normalizeForSearch(query.trim());
  if (!q) return false;
  return normalizeForSearch(task.code).includes(q) || normalizeForSearch(task.title).includes(q);
}

/** Las que coinciden, en el orden en que se leen en el tablero (el que se le pasa). */
export function searchMatches<T extends Pick<TaskResponse, 'code' | 'title'>>(tasks: readonly T[], query: string): T[] {
  return query.trim() ? tasks.filter(task => matchesSearch(task, query)) : [];
}

/** «2 de 5», «Sin resultados» o nada si no se busca. */
export function searchStatus(current: number, total: number, query: string): string {
  if (!query.trim()) return '';
  if (total === 0) return 'Sin resultados';
  return `${current + 1} de ${total}`;
}
