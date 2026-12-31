import type { TaskColor, TaskPriority, TaskResponse } from '../../core/services/board-api.service';
import { dueMoment, isOverdue } from '../../shared/deadline';
import { TASK_COLORS } from '../../shared/task-colors';

/**
 * Filtros del tablero (especificación del Hito 3, §10; diseño §10.1). Solo en la pantalla: el tablero ya trae todas sus
 * tareas activas. No se guardan en ningún sitio y se pierden al recargar (PO 10 y 11).
 */

/** «Asignadas a mí» y «Sin responsable» en el grupo de personas; el resto de valores son ids de miembros. */
export const ASSIGNED_TO_ME = 'ME';
export const NO_ASSIGNEE = 'NONE';

export type DueFilter = 'OVERDUE' | 'NEXT_7_DAYS' | 'NONE';
/** «NONE» es «Sin color». */
export type ColorFilter = TaskColor | 'NONE';

export interface BoardFilters {
  readonly people: ReadonlySet<string>;
  readonly priorities: ReadonlySet<TaskPriority>;
  readonly due: ReadonlySet<DueFilter>;
  readonly colors: ReadonlySet<ColorFilter>;
}

export type FilterGroup = keyof BoardFilters;
export type FilterValue<G extends FilterGroup> = BoardFilters[G] extends ReadonlySet<infer V> ? V : never;

export const NO_FILTERS: BoardFilters = { people: new Set(), priorities: new Set(), due: new Set(), colors: new Set() };

export const DUE_FILTERS: readonly { code: DueFilter; label: string }[] = [
  { code: 'OVERDUE', label: 'Vencidas' },
  { code: 'NEXT_7_DAYS', label: 'Vencen en los próximos 7 días' },
  { code: 'NONE', label: 'Sin fecha' }
];

/** Los 8 colores y, al final, «Sin color» (especificación §10), con la variable de su tono. */
export const COLOR_FILTERS: readonly { code: ColorFilter; label: string; cssVar: string }[] = [
  ...TASK_COLORS.filter(c => c.code !== null).map(c => ({ code: c.code as TaskColor, label: c.label, cssVar: c.cssVar })),
  ...TASK_COLORS.filter(c => c.code === null).map(c => ({ code: 'NONE' as const, label: c.label, cssVar: c.cssVar }))
];

/** Lo que el filtro necesita de una tarea. */
export type FilterableTask = Pick<TaskResponse, 'priority' | 'color' | 'dueDate' | 'dueAt' | 'archived' | 'assignees'>;

export function isFilterOn<G extends FilterGroup>(filters: BoardFilters, group: G, value: FilterValue<G>): boolean {
  return (filters[group] as ReadonlySet<FilterValue<G>>).has(value);
}

/** Marca o desmarca una opción. Devuelve unos filtros nuevos: los de antes no cambian. */
export function toggleFilter<G extends FilterGroup>(filters: BoardFilters, group: G, value: FilterValue<G>): BoardFilters {
  const next = new Set(filters[group] as ReadonlySet<FilterValue<G>>);
  if (next.has(value)) next.delete(value);
  else next.add(value);
  return { ...filters, [group]: next };
}

/** Cuántas opciones hay marcadas, entre todos los grupos: es el número del botón «Filtros». */
export function activeFilterCount(filters: BoardFilters): number {
  return filters.people.size + filters.priorities.size + filters.due.size + filters.colors.size;
}

/**
 * Quita de las personas marcadas a quien ya no es miembro (ha salido o le han retirado): ya no sale en la lista y no
 * se podría desmarcar. «Asignadas a mí» y «Sin responsable» se quedan. Si no cambia nada, devuelve los mismos filtros.
 */
export function keepMembers(filters: BoardFilters, memberIds: ReadonlySet<string>): BoardFilters {
  const people = [...filters.people].filter(p => p === ASSIGNED_TO_ME || p === NO_ASSIGNEE || memberIds.has(p));
  return people.length === filters.people.size ? filters : { ...filters, people: new Set(people) };
}

const WEEK_DAYS = 7;
const WEEK_MS = WEEK_DAYS * 24 * 60 * 60 * 1000;

/**
 * «Vencen en los próximos 7 días»: desde ahora hasta dentro de 7 días, sin las ya vencidas (especificación §10). Con
 * hora, hasta el mismo instante de dentro de 7 días; sin hora, hasta el día de dentro de 7 días, incluido.
 */
export function dueWithinWeek(task: FilterableTask, now: number): boolean {
  const moment = dueMoment(task);
  if (moment === null || isOverdue(task, now)) return false;
  if (task.dueAt) return moment <= now + WEEK_MS;
  const today = new Date(now);
  // Sin hora vence al terminar su día: el último que cuenta es el de dentro de 7 días, que termina al empezar el 8.º.
  return moment <= new Date(today.getFullYear(), today.getMonth(), today.getDate() + WEEK_DAYS + 1).getTime();
}

function matchesPerson(task: FilterableTask, person: string, me: string | null): boolean {
  if (person === NO_ASSIGNEE) return task.assignees.length === 0;
  const userId = person === ASSIGNED_TO_ME ? me : person;
  return userId !== null && task.assignees.some(a => a.userId === userId);
}

function matchesDue(task: FilterableTask, due: DueFilter, now: number): boolean {
  if (due === 'NONE') return !task.dueDate && !task.dueAt;
  return due === 'OVERDUE' ? isOverdue(task, now) : dueWithinWeek(task, now);
}

/** Un grupo sin nada marcado no filtra; con algo marcado, vale cualquiera de lo marcado («o»). */
function anyOf<V>(selected: ReadonlySet<V>, test: (value: V) => boolean): boolean {
  return selected.size === 0 || [...selected].some(test);
}

/**
 * La tarea cumple los filtros (especificación §10): dentro de un grupo, cualquiera de lo marcado; entre grupos, todos.
 * {@code me} es el id de quien mira, para «Asignadas a mí».
 */
export function matchesFilters(task: FilterableTask, filters: BoardFilters, now: number, me: string | null): boolean {
  return anyOf(filters.people, p => matchesPerson(task, p, me))
    && anyOf(filters.priorities, p => task.priority === p)
    && anyOf(filters.due, d => matchesDue(task, d, now))
    && anyOf(filters.colors, c => (task.color ?? 'NONE') === c);
}

/** «3 ocultas por los filtros»: lo que el buscador encuentra pero no se ve (PO, 31/12/2026). Vacío si no hay. */
export function hiddenHitsNote(hidden: number): string {
  if (hidden <= 0) return '';
  return hidden === 1 ? '1 oculta por los filtros' : `${hidden} ocultas por los filtros`;
}
